import java.util.List;

/**
 * WaveSpawner - manages the 5-wave Cybergrind sequence.
 *
 * KEY THREADING CONCEPT: between waves, WaveSpawner calls
 * state.waitForWaveClear() which internally calls Condition.await().
 * This releases the lock so enemy threads can still run and die.
 * Once the last enemy dies, EnemyThread calls killEnemy() which
 * calls waveCleared.signalAll() to wake us back up.
 *
 * Without Condition.await() (e.g., using Thread.sleep or busy-wait),
 * we'd either waste CPU or hold the lock and deadlock enemy threads.
 */
public class WaveSpawner implements Runnable {

    // wave definitions: each int[] is { type, count }
    private static final int[][][] WAVES = {
        { {0,3}                      },  // Wave 1: 3 Filth
        { {0,2}, {1,1}               },  // Wave 2: 2 Filth, 1 Stray
        { {0,1}, {1,2}, {2,1}        },  // Wave 3: 1 Filth, 2 Stray, 1 Schism
        { {1,2}, {2,2}               },  // Wave 4: 2 Stray, 2 Schism
        { {0,1}, {1,2}, {2,3}        },  // Wave 5: FINAL WAVE
    };

    private final GameState      state;
    private final List<Thread>   allThreads; // track for shutdown

    public WaveSpawner(GameState state, List<Thread> allThreads) {
        this.state      = state;
        this.allThreads = allThreads;
    }

    @Override
    public void run() {
        try {
            for (int w = 0; w < WAVES.length && !state.isGameOver(); w++) {
                int waveNum = w + 1;
                state.setWave(waveNum);

                // shift tiles between waves (tile-shifting thread concept)
                if (w > 0) {
                    state.waveStatus = "SHIFTING TILES";
                    state.shiftTiles(waveNum);
                    Thread.sleep(600);
                }

                state.waveStatus = "SPAWNING WAVE " + waveNum;
                Thread.sleep(400);

                // spawn enemy threads for this wave
                for (int[] group : WAVES[w]) {
                    int type  = group[0];
                    int count = group[1];
                    for (int i = 0; i < count && !state.isGameOver(); i++) {
                        Enemy e = state.spawnEnemy(type);
                        if (e == null) continue;
                        Thread t = new Thread(new EnemyThread(state, e),
                                Enemy.NAMES[type] + "-" + e.id);
                        allThreads.add(t);
                        t.setDaemon(true);
                        t.start();
                        Thread.sleep(120); // stagger spawns
                    }
                }

                // BLOCK here until all enemies in this wave are dead
                // Condition.await() releases the lock - enemy threads can still run
                state.waveStatus = "AWAIT WAVE " + waveNum + " CLEAR";
                state.waitForWaveClear();

                if (!state.isGameOver()) {
                    state.waveStatus = "WAVE " + waveNum + " CLEARED";
                    Thread.sleep(800);
                }
            }

            if (!state.isGameOver()) {
                state.waveStatus = "ALL WAVES CLEARED";
                state.statusMsg  = "MACHINE WINS. BLOOD FOR THE BLOOD MACHINE.";
                state.gameOver   = true;
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
