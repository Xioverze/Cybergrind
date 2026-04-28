import java.util.*;

/**
 * CybergrindSim - ULTRAKILL Cybergrind multithreading simulation.
 *
 * THREADS RUNNING SIMULTANEOUSLY:
 *
 *   RenderThread         - redraws terminal every 220ms
 *   WaveSpawner          - manages 5-wave sequence
 *                          uses Condition.await (waveCleared) between waves
 *   EnemyThread (×N)     - one per enemy, moves toward V1 independently
 *                          each uses Thread.sleep outside lock
 *   BloodMachineThread   - uses Condition.await (bloodReady) until blood>=50
 *   StyleDecayThread     - decrements style every 1.5s
 *   V1AttackThread       - V1 shoots closest enemy every 700ms
 *
 * All shared state lives in GameState and is protected by a ReentrantLock.
 * No thread ever holds the lock while sleeping.
 * God this whole project was annoying, put way too much effort into it and I'm not even proud of it.
 */
public class CybergrindSim {

    public static void main(String[] args) throws InterruptedException {

        GameState       state      = new GameState();
        List<Thread>    allThreads = new ArrayList<>();

        // ── Renderer ─────────────────────────────────────────────────────────
        Thread renderThread = new Thread(new Renderer(state), "Renderer");
        renderThread.setDaemon(true);
        renderThread.start();

        // ── Blood Machine ─────────────────────────────────────────────────────
        // Blocks (Condition.await) until blood >= 50, then heals V1.
        // Loops until game over.
        Thread bloodMachine = new Thread(() -> {
            try {
                while (!state.isGameOver()) {
                    state.bloodMachineHeal();
                    Thread.sleep(200);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "BloodMachine");
        bloodMachine.setDaemon(true);
        bloodMachine.start();

        // ── Style Decay ───────────────────────────────────────────────────────
        Thread styleDecay = new Thread(() -> {
            try {
                while (!state.isGameOver()) {
                    Thread.sleep(1500);
                    state.decayStyle();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "StyleDecay");
        styleDecay.setDaemon(true);
        styleDecay.start();

        // ── V1 Auto-Attack ────────────────────────────────────────────────────
        // Represents V1's relentless aggression.
        Thread v1Attack = new Thread(() -> {
            try {
                while (!state.isGameOver()) {
                    Thread.sleep(700);
                    state.v1Attack();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "V1-Attack");
        v1Attack.setDaemon(true);
        v1Attack.start();

        // ── Wave Spawner ──────────────────────────────────────────────────────
        // This is the "main" game logic thread.
        Thread waveThread = new Thread(
                new WaveSpawner(state, allThreads), "WaveSpawner");
        waveThread.start();

        // wait for game to end
        waveThread.join();

        // give renderer one final draw
        Thread.sleep(500);

        // clean up enemy threads
        for (Thread t : allThreads)
            if (t.isAlive()) t.interrupt();

        // print final summary below the frame
        System.out.println();
        System.out.println("  ─── THREADS USED ──────────────────────────");
        System.out.println("  1 × Renderer          (220ms redraw loop)");
        System.out.println("  1 × WaveSpawner       (Condition.await between waves)");
        System.out.println("  1 × BloodMachineThread(Condition.await until blood≥50)");
        System.out.println("  1 × StyleDecayThread  (independent decay timer)");
        System.out.println("  1 × V1AttackThread    (independent attack timer)");
        System.out.printf("  %d × EnemyThread        (one per enemy, one per wave)%n",
                state.kills + state.liveEnemyCount());
        System.out.println("  ─────────────────────────────────────────────");
        System.out.println("  All shared state protected by ReentrantLock.");
        System.out.println("  No thread holds the lock while sleeping.");
        System.out.println();
    }
}
