/**
 * Enemy data. Each enemy runs in its own thread (see EnemyThread).
 * Shared across multiple threads so all mutable fields are accessed
 * only through synchronized GameState methods.
 */
public class Enemy {
    public final int  id;
    public       int  x, y;
    public       int  hp;
    public final int  type;
    public volatile boolean alive = true;
    public String threadName = "?";

    // per-type stats: { maxHp, damage, bloodDrop, moveDelayMs }
    public static final int[][] STATS = {
        { 30,  8, 10, 350 },   // 0 = FILTH
        { 50, 14, 15, 550 },   // 1 = STRAY
        { 80, 22, 25, 750 },   // 2 = SCHISM
    };
    public static final String[] NAMES  = { "Filth",  "Stray",  "Schism" };
    public static final char[]   GLYPHS = { 'f',      's',      'h'      };

    // ANSI colours per type, pretty useless now since I switched to Swing
    public static final String[] ANSI = {
        "\033[1;31m",   // Filth  = bold red
        "\033[1;33m",   // Stray  = bold yellow
        "\033[1;35m",   // Schism = bold magenta
    };

    public Enemy(int id, int x, int y, int type) {
        this.id   = id;
        this.x    = x;
        this.y    = y;
        this.type = type;
        this.hp   = STATS[type][0];
    }
}
