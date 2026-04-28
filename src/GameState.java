import java.util.*;
import java.util.concurrent.locks.*;

/**
 * GameState - single source of truth for the Cybergrind simulation.
 *
 * Threading design:
 *   lock            - ReentrantLock protecting ALL mutable fields
 *   waveCleared     - Condition: WaveSpawner awaits this until enemies.isEmpty()
 *   bloodReady      - Condition: BloodMachineThread awaits this until blood >= 50
 * Every method that touches mutable state acquires/releases the lock.
 * Threads never hold the lock while sleeping.
 */
public class GameState {

    // ── grid ────────────────────────────────────────────────────────────────
    public static final int GRID  = 7;
    public static final int V1_X  = 3;
    public static final int V1_Y  = 3;
    public static final int SOLID = 0;
    public static final int RAISE = 1;
    public static final int PIT   = 2;

    final int[][] grid = new int[GRID][GRID];

    // ── enemies ──────────────────────────────────────────────────────────────
    final List<Enemy> enemies   = new ArrayList<>();
    int               enemyIdSeq = 0;

    // ── V1 stats ─────────────────────────────────────────────────────────────
    double v1Hp     = 100;
    double v1Blood  = 0;
    int    v1Style  = 4;     // 0=D 1=C 2=B 3=A 4=S 5=S+
    int    styleTicks = 0;

    // ── game meta ─────────────────────────────────────────────────────────────
    int     wave    = 0;
    int     kills   = 0;
    int     score   = 0;
    boolean gameOver = false;
    String  statusMsg = "";

    // ── thread-status strings (written by each thread, read by renderer) ──────
    volatile String waveStatus  = "STARTING";
    volatile String bloodStatus = "IDLE";
    volatile int    activeEnemyThreads = 0;

    // ── synchronisation ───────────────────────────────────────────────────────
    final Lock      lock        = new ReentrantLock();
    final Condition waveCleared = lock.newCondition();
    final Condition bloodReady  = lock.newCondition();

    // ─────────────────────────────────────────────────────────────────────────

    public GameState() { initGrid(new Random(7)); }

    private void initGrid(Random rng) {
        for (int y = 0; y < GRID; y++)
            for (int x = 0; x < GRID; x++) {
                // safe zone around V1
                if (Math.abs(x - V1_X) <= 1 && Math.abs(y - V1_Y) <= 1) {
                    grid[y][x] = SOLID;
                } else {
                    int r = rng.nextInt(10);
                    grid[y][x] = (r < 6) ? SOLID : (r < 8) ? RAISE : PIT;
                }
            }
    }

    // ── enemy lifecycle ───────────────────────────────────────────────────────

    /** Spawn an enemy on an edge tile. Returns null if no valid tile found. */
    public Enemy spawnEnemy(int type) {
        lock.lock();
        try {
            // collect edge tiles that are SOLID or RAISE and unoccupied
            List<int[]> candidates = new ArrayList<>();
            for (int x = 0; x < GRID; x++) {
                tryEdge(candidates, x, 0);
                tryEdge(candidates, x, GRID - 1);
            }
            for (int y = 1; y < GRID - 1; y++) {
                tryEdge(candidates, 0, y);
                tryEdge(candidates, GRID - 1, y);
            }
            if (candidates.isEmpty()) return null;
            int[] pos = candidates.get(new Random().nextInt(candidates.size()));
            Enemy e = new Enemy(enemyIdSeq++, pos[0], pos[1], type);
            enemies.add(e);
            return e;
        } finally {
            lock.unlock();
        }
    }

    private void tryEdge(List<int[]> out, int x, int y) {
        if (grid[y][x] == PIT) return;
        for (Enemy e : enemies)
            if (e.alive && e.x == x && e.y == y) return;
        out.add(new int[]{x, y});
    }

    /**
     * Move enemy one step toward V1. Handles pit deaths and V1 collision.
     * LOCK is acquired internally — caller must NOT hold it.
     */
    public void moveEnemy(Enemy e) {
        lock.lock();
        try {
            if (!e.alive || gameOver) return;

            int dx = Integer.signum(V1_X - e.x);
            int dy = Integer.signum(V1_Y - e.y);
            int distX = Math.abs(V1_X - e.x);
            int distY = Math.abs(V1_Y - e.y);

            int nx = e.x + (distX >= distY && distX > 0 ? dx : 0);
            int ny = e.y + (distY  >  distX && distY > 0 ? dy : 0);
            if (nx == e.x && ny == e.y) { // didn't move — try other axis
                nx = e.x + (distX > 0 ? dx : 0);
                ny = e.y + (distY > 0 ? dy : 0);
            }

            // bounds check
            if (nx < 0 || nx >= GRID || ny < 0 || ny >= GRID) return;

            // V1 collision → attack
            if (nx == V1_X && ny == V1_Y) {
                attackV1(e);
                return;
            }

            // pit → enemy falls
            if (grid[ny][nx] == PIT) {
                killEnemy(e, true);
                return;
            }

            // occupied by another enemy → skip this tick
            for (Enemy other : enemies)
                if (other.alive && other != e && other.x == nx && other.y == ny)
                    return;

            e.x = nx;
            e.y = ny;
        } finally {
            lock.unlock();
        }
    }

    /** V1 shoots the closest living enemy. */
    public void v1Attack() {
        lock.lock();
        try {
            if (gameOver || enemies.isEmpty()) return;
            Enemy closest = null;
            int   minDist = Integer.MAX_VALUE;
            for (Enemy e : enemies) {
                if (!e.alive) continue;
                int d = Math.abs(e.x - V1_X) + Math.abs(e.y - V1_Y);
                if (d < minDist) { minDist = d; closest = e; }
            }
            if (closest == null) return;
            int dmg = 18 + new Random().nextInt(12); // 18-29
            closest.hp -= dmg;
            score += 10;
            if (closest.hp <= 0) killEnemy(closest, false);
        } finally {
            lock.unlock();
        }
    }

    /** Nocturnal System: blocks (Condition.await) until blood >= 50. */
    public void bloodMachineHeal() throws InterruptedException {
        lock.lock();
        try {
            while (v1Blood < 50 && !gameOver) {
                bloodStatus = "AWAIT (blood " + (int)v1Blood + "/50)";
                bloodReady.await();
            }
            if (gameOver) return;
            v1Blood -= 50;
            double healed = Math.min(100 - v1Hp, 30);
            v1Hp = Math.min(v1Hp + healed, 100);
            bloodStatus = String.format("FIRED +%.0f HP", healed);
        } finally {
            lock.unlock();
        }
    }

    /** Style decay — called periodically by StyleDecayThread. */
    public void decayStyle() {
        lock.lock();
        try {
            styleTicks++;
            if (styleTicks >= 4 && v1Style > 0) {
                v1Style--;
                styleTicks = 0;
            }
        } finally {
            lock.unlock();
        }
    }

    /** Tile shift between waves. */
    public void shiftTiles(int waveNum) {
        lock.lock();
        try {
            Random rng = new Random(waveNum * 31L);
            for (int y = 0; y < GRID; y++)
                for (int x = 0; x < GRID; x++) {
                    if (Math.abs(x - V1_X) <= 1 && Math.abs(y - V1_Y) <= 1) continue;
                    if (rng.nextInt(3) == 0)
                        grid[y][x] = rng.nextInt(3);
                }
        } finally {
            lock.unlock();
        }
    }

    /** WaveSpawner calls this to block until enemies == 0. */
    public void waitForWaveClear() throws InterruptedException {
        lock.lock();
        try {
            while (!enemies.isEmpty() && !gameOver)
                waveCleared.await();
        } finally {
            lock.unlock();
        }
    }

    public void setWave(int w) {
        lock.lock(); try { wave = w; } finally { lock.unlock(); }
    }

    public boolean isGameOver() { return gameOver; }

    public int liveEnemyCount() {
        lock.lock();
        try {
            int n = 0;
            for (Enemy e : enemies) if (e.alive) n++;
            return n;
        } finally {
            lock.unlock();
        }
    }

    // ── private helpers (must be called while holding lock) ──────────────────

    private void attackV1(Enemy e) {
        int dmg = Enemy.STATS[e.type][1];
        v1Hp -= dmg;
        if (v1Style > 0) v1Style--;
        if (v1Hp <= 0) {
            gameOver = true;
            statusMsg = "YOU DIED. " + Enemy.NAMES[e.type].toUpperCase() + " ENDS YOU.";
            waveCleared.signalAll();
            bloodReady.signalAll();
        }
    }

    private void killEnemy(Enemy e, boolean pit) {
        if (!e.alive) return;
        e.alive = false;
        enemies.remove(e);
        kills++;
        score += pit ? 50 : 200;
        v1Blood  += Enemy.STATS[e.type][2];
        if (v1Style < 5) { v1Style++; styleTicks = 0; }
        bloodReady.signalAll();
        if (enemies.isEmpty()) waveCleared.signalAll();
    }

    // ── snapshot for renderer (lock-safe copy) ────────────────────────────────

    public Snap snapshot() {
        lock.lock();
        try {
            int[][] g = new int[GRID][GRID];
            for (int y = 0; y < GRID; y++) g[y] = grid[y].clone();

            List<int[]> epos = new ArrayList<>();
            for (Enemy e : enemies)
                if (e.alive)
                    epos.add(new int[]{e.x, e.y, e.type});

            return new Snap(g, epos, v1Hp, v1Blood, v1Style,
                    wave, kills, score, gameOver, statusMsg,
                    waveStatus, bloodStatus, activeEnemyThreads);
        } finally {
            lock.unlock();
        }
    }

    // ── immutable snapshot ────────────────────────────────────────────────────

    public static class Snap {
        public final int[][]    grid;
        public final List<int[]>enemies;
        public final double     hp, blood;
        public final int        style, wave, kills, score;
        public final boolean    over;
        public final String     msg, waveStatus, bloodStatus;
        public final int        activeEnemies;

        Snap(int[][] grid, List<int[]> enemies, double hp, double blood,
             int style, int wave, int kills, int score,
             boolean over, String msg,
             String waveStatus, String bloodStatus, int activeEnemies) {
            this.grid          = grid;
            this.enemies       = enemies;
            this.hp            = hp;
            this.blood         = blood;
            this.style         = style;
            this.wave          = wave;
            this.kills         = kills;
            this.score         = score;
            this.over          = over;
            this.msg           = msg;
            this.waveStatus    = waveStatus;
            this.bloodStatus   = bloodStatus;
            this.activeEnemies = activeEnemies;
        }
    }
}
