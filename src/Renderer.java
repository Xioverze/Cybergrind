import javax.swing.*;
import java.awt.*;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
/**
 * Renderer - draws the Cybergrind to the Swing output every 220 ms.
 * Takes a lock-safe snapshot from GameState, then does all I/O outside the lock.
 */
public class Renderer extends JPanel implements Runnable {

    private final GameState state;
    private GameState.Snap snap;
    private Font vcrFont;
    private float shake = 0f;
    private int shakeTicks = 0;
    private final Map<String, Integer> hitFlash = new HashMap<>();

    // death sequence state
    private boolean dead = false;
    private int deathLineIndex = 0;
    private boolean gameOverScreen = false;

    private static final Object[][] DEATH_LINES = {
            {"WARNING: EXTREME DAMAGE SUSTAINED.",          "orange"},
            {"RUNNING DIAGNOSTIC",                          "orange"},
            {"ERROR: ARM CORE MODULE #1 NOT RESPONDING",   "red"},
            {"ERROR: ARM CORE MODULE #2 NOT RESPONDING",   "red"},
            {"WARNING: COMBAT SYSTEMS INOPERABLE",         "orange"},
            {"ATTEMPTING RECONSTRUCTION",                  "orange"},
            {"ERROR: SELF-REPAIR NEXUS NOT RESPONDING",    "red"},
            {"INSUFFICIENT BLOOD.",                        "red"},
            {"INSUFFICIENT BLOOD.",                        "red"},
            {"INITIATING ESCAPE PROTOCOL",                 "orange"},
            {"ATTEMPTING CONNECTION WITH LIMBIC MODULES",  "orange"},
            {"ERROR: LEG CORE MODULE #1 NOT RESPONDING",   "red"},
            {"ERROR: LEG CORE MODULE #2 NOT RESPONDING",   "red"},
            {"WARNING: UNABLE TO SUSTAIN MOTOR FUNCTIONS", "orange"},
            {"ERROR: VISUAL CORTEX MALFUNCTION",           "red"},
            {"ERROR: LIMBIC FUNCTION NOT RESPONDING",      "red"},
            {"INSUFFICIENT BLOOD.",                        "red"},
            {"INSUFFICIENT BLOOD.",                        "red"},
            {"WARNING: UNABLE TO SUSTAIN INTERNAL ORGANS", "orange"},
            {"! PULSE FAILURE !",                          "red"},
            {"! PULSE FAILURE !",                          "red"},
            {"! PULSE FAILURE !",                          "red"},
            {"-!- SHUTDOWN IMMINENT -!-",                  "red"},
            {"ERROR: NO VOCAL INTERFACE DETECTED. UNABLE TO COMPLETE TASK", "red"},
            {"! PULSE FAILURE !",                          "red"},
            {"! PULSE FAILURE !",                          "red"},
            {"INSUFFICIENT BLOOD",                         "red"},
            {"INSUFFICIENT BLOOD",                         "red"},
            {"WARNING: UNABLE TO SUSTAIN BASIC FUNCTIONS", "orange"},
            {"-!- SHUTDOWN IMMINENT -!-",                  "red"},
            {"-!- SHUTDOWN IMMINENT -!-",                  "red"},
            {"I DON'T WANT TO DIE.",                       "red"},
            {"I DON'T WANT TO DIE.",                       "red"},
            {"I DON'T WANT TO DIE.",                       "red"},
            {"I DON'T WANT TO DIE.",                       "red"},
            {"I DON'T WANT TO DIE.",                       "red"},
            {"I DON'T WANT TO DIE.",                       "red"},
    };

    private static final Color BG        = new Color(0x0A0A0A);
    private static final Color PANEL     = new Color(0x111111);
    private static final Color GREY_MID  = new Color(0x2A2A2A);
    private static final Color WHITE     = new Color(0xEEEEEE);
    private static final Color RED       = new Color(0xCC0000);
    private static final Color ORANGE    = new Color(0xFF8800);
    private static final Color CYAN      = new Color(0x00CCCC);
    private static final Color BLUE      = new Color(0x0B03FF);

    public Renderer(GameState state) {
        this.state = state;
        setBackground(BG);
        loadFont();
    }

    private void loadFont() {
        try (InputStream is = getClass().getResourceAsStream("/VCR_OSD_Mono.ttf")) {
            if (is != null) {
                Font base = Font.createFont(Font.TRUETYPE_FONT, is);
                GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(base);
                vcrFont = base.deriveFont(Font.PLAIN, 14f);
            } else {
                throw new RuntimeException("font missing");
            }
        } catch (Exception e) {
            vcrFont = new Font("Monospaced", Font.PLAIN, 14);
        }
    }

    public void addShake(float intensity) {
        shake += intensity;
        shakeTicks = 6;
    }

    public void flashEnemy(int x, int y) {
        hitFlash.put(x + "," + y, 6);
    }

    /** Call this from game logic when V1's HP hits 0. */
    public void triggerDeath() {
        dead = true;
        deathLineIndex = 0;
        gameOverScreen = false;
    }

    @Override
    public void run() {
        JFrame frame = new JFrame("cybergrind");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1100, 800);
        frame.setContentPane(this);
        frame.setVisible(true);

        try {
            while (!Thread.currentThread().isInterrupted()) {

                if (dead && !gameOverScreen) {
                    if (deathLineIndex < DEATH_LINES.length) {
                        deathLineIndex++;
                        repaint();
                        Thread.sleep(100);
                    } else {
                        repaint();
                        Thread.sleep(500);
                        gameOverScreen = true;
                        repaint();
                    }
                    continue;
                }

                if (!gameOverScreen) {
                    snap = state.snapshot();

                    // Auto-trigger death sequence when GameState sets gameOver
                    if (snap.over && !dead) {
                        triggerDeath();
                        continue;
                    }

                    if (shakeTicks > 0) shakeTicks--;
                    else shake *= 0.85f;

                    hitFlash.replaceAll((k, v) -> Math.max(0, v - 1));
                }

                repaint();
                Thread.sleep(220);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    // death stuff
    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;

        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,  RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        // Clear to black
        g2.setColor(BG);
        g2.fillRect(0, 0, getWidth(), getHeight());

        if (gameOverScreen) {
            drawGameOver(g2);
            return;
        }

        if (dead) {
            drawDeathSequence(g2);
            return;
        }

        if (snap == null) return;

        int ox = (int)(Math.random() * shake * 6 - shake * 3);
        int oy = (int)(Math.random() * shake * 6 - shake * 3);
        g2.translate(ox, oy);

        drawBackground(g2);
        drawHeader(g2);
        drawBars(g2);
        drawGrid(g2);

        g2.translate(-ox, -oy);
    }

    private void drawDeathSequence(Graphics2D g2) {
        g2.setFont(vcrFont.deriveFont(Font.BOLD, 15f));

        int x = 60;
        int startY = 60;
        int lineHeight = 22;

        for (int i = 0; i < deathLineIndex && i < DEATH_LINES.length; i++) {
            String text  = (String) DEATH_LINES[i][0];
            String color = (String) DEATH_LINES[i][1];

            g2.setColor(color.equals("orange") ? ORANGE : RED);

            // Flicker effect on the most recently revealed line
            if (i == deathLineIndex - 1 && Math.random() < 0.4) {
                g2.setColor(g2.getColor().brighter());
            }

            g2.drawString(text, x, startY + i * lineHeight);
        }
    }

    private void drawGameOver(Graphics2D g2) {
        // Dim red scanline atmosphere
        for (int i = 0; i < getHeight(); i += 4) {
            g2.setColor(new Color(80, 0, 0, 18));
            g2.fillRect(0, i, getWidth(), 2);
        }

        String line1 = "GAME";
        String line2 = "OVER";

        Font bigFont = vcrFont.deriveFont(Font.BOLD, 120f);
        g2.setFont(bigFont);
        FontMetrics fm = g2.getFontMetrics();

        int cx = getWidth() / 2;
        int cy = getHeight() / 2;

        // Shadow
        g2.setColor(new Color(80, 0, 0, 160));
        g2.drawString(line1, cx - fm.stringWidth(line1) / 2 + 4, cy - 20 + 4);
        g2.drawString(line2, cx - fm.stringWidth(line2) / 2 + 4, cy + fm.getAscent() - 20 + 4);

        // Main text — red
        g2.setColor(RED);
        g2.drawString(line1, cx - fm.stringWidth(line1) / 2, cy - 20);
        g2.drawString(line2, cx - fm.stringWidth(line2) / 2, cy + fm.getAscent() - 20);

        // Thin highlight pass
        g2.setColor(new Color(255, 80, 80, 60));
        g2.drawString(line1, cx - fm.stringWidth(line1) / 2 - 1, cy - 21);
        g2.drawString(line2, cx - fm.stringWidth(line2) / 2 - 1, cy + fm.getAscent() - 21);
    }

    private void drawBackground(Graphics2D g2) {
        g2.setColor(BG);
        g2.fillRect(0, 0, getWidth(), getHeight());
    }
    // style
    private static final String[] STYLE_LABELS = {"D", "C", "B", "A", "S", "SS"};
    private String getStyleLabel(int style) {
        if (style < 0) return "D";
        if (style >= STYLE_LABELS.length) return "SSS";
        return STYLE_LABELS[style];
    }
    // Header/Stats
    private void drawHeader(Graphics2D g2) {
        g2.setFont(vcrFont.deriveFont(Font.BOLD, 22f));

        g2.setColor(PANEL);
        g2.fillRoundRect(20, 20, getWidth() - 40, 60, 14, 14);

        g2.setColor(new Color(0x220000));
        g2.fillRect(20, 80, getWidth() - 40, 2);

        g2.setColor(new Color(0xFF4444));
        g2.drawString("CYBERGRIND", 40, 55);

        g2.setFont(vcrFont);
        g2.setColor(WHITE);
        g2.drawString("WAVE " + snap.wave + "/5", 260, 55);
        g2.drawString("STYLE " + getStyleLabel(snap.style), 360, 55);
        g2.drawString("KILLS " + snap.kills, 460, 55);
        g2.drawString("SCORE " + snap.score, 560, 55);
    }

    private void drawBars(Graphics2D g2) {
        drawBar(g2, "HP",    snap.hp,    100, CYAN, 40, 120);
        drawBar(g2, "BLOOD", snap.blood, 100, RED,  40, 150);
    }

    private void drawBar(Graphics2D g2, String label, double val, double max,
                         Color c, int x, int y) {
        int w    = 260;
        int fill = (int)((val / max) * w);

        g2.setColor(PANEL);
        g2.fillRoundRect(x, y - 12, w, 16, 10, 10);

        g2.setColor(GREY_MID);
        g2.drawRoundRect(x, y - 12, w, 16, 10, 10);

        g2.setColor(c);
        g2.fillRoundRect(x, y - 12, fill, 16, 10, 10);

        g2.setColor(WHITE);
        g2.drawString(label + " " + (int)val, x + w + 10, y);
    }
    // Grid
    private void drawGrid(Graphics2D g2) {
        int startX = 40;
        int startY = 200;
        int size   = 16;

        for (int y = 0; y < GameState.GRID; y++)
            for (int x = 0; x < GameState.GRID; x++)
                drawCell(g2, x, y, startX + x * size, startY + y * size);
    }

    private void drawCell(Graphics2D g2, int x, int y, int px, int py) {
        if (x == GameState.V1_X && y == GameState.V1_Y) {
            g2.setColor(BLUE);
            g2.fillRect(px, py, 14, 14);
            return;
        }

        for (int[] e : snap.enemies) {
            if (e[0] == x && e[1] == y) {
                String key  = x + "," + y;
                int    flash = hitFlash.getOrDefault(key, 0);

                Color c = switch (e[2]) {
                    case 0 -> new Color(180, 180, 180);
                    case 1 -> new Color(80,  200, 255);
                    case 2 -> new Color(255, 80,  200);
                    default -> RED;
                };

                if (flash > 0) c = WHITE;

                g2.setColor(c);
                g2.fillRect(px, py, 14, 14);
                return;
            }
        }

        switch (snap.grid[y][x]) {
            case GameState.RAISE -> {
                g2.setColor(new Color(0xFFCC00));
                g2.fillRect(px, py, 14, 14);
                g2.setColor(new Color(255, 240, 120, 120));
                g2.drawRect(px, py, 14, 14);
            }
            case GameState.PIT -> {
                g2.setColor(new Color(0x050505));
                g2.fillRect(px, py, 14, 14);
                g2.setColor(new Color(0x0F0F0F));
                g2.drawRect(px + 2, py + 2, 10, 10);
                if ((x + y + snap.wave) % 7 == 0) {
                    g2.setColor(new Color(30, 0, 0));
                    g2.fillRect(px + 4, py + 4, 6, 6);
                }
            }
            default -> {
                g2.setColor(new Color(0x2A2A2A));
                g2.fillRect(px, py, 14, 14);
            }
        }
    }
}