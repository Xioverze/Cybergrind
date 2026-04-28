/**
 * EnemyThread - one thread per enemy.
 *
 * Each enemy runs independently, moving toward V1 every moveDelay ms.
 * Demonstrates: per-task threads, Thread.sleep without holding lock,
 * and cooperative termination via enemy.alive / game over checks.
 */
public class EnemyThread implements Runnable {
    private final GameState state;
    private final Enemy     enemy;
    private final int       moveDelay;

    public EnemyThread(GameState state, Enemy enemy) {
        this.state     = state;
        this.enemy     = enemy;
        this.moveDelay = Enemy.STATS[enemy.type][3];
    }

    @Override
    public void run() {
        enemy.threadName = Thread.currentThread().getName();
        state.activeEnemyThreads++;
        try {
            // run until dead, game over, or interrupted
            while (!Thread.currentThread().isInterrupted()
                   && enemy.alive
                   && !state.isGameOver()) {

                Thread.sleep(moveDelay); // sleep WITHOUT holding lock
                state.moveEnemy(enemy); // acquires + releases lock internally
            }
        } catch (InterruptedException e) {
            // clean shutdown requested
            Thread.currentThread().interrupt();
        } finally {
            state.activeEnemyThreads--;
        }
    }
}
