import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;

/**
 * GamePanel class
 * A class that extends JPanel
 * Constructor sets background color, initializes the sprite array, and starts an animation timer
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

class GamePanel extends JPanel {
    // A list that contains the sprites to be animated
    private final ArrayList<Sprite> sprites;
    // The sprite the keyboard controls (first player sprite added)
    private Sprite player;
    // Set of currently pressed key codes
    private final Set<Integer> keysDown = new HashSet<>();
    // Sprites queued to be added during a tick (e.g. enemy projectiles).
    // Applied at the end of the tick so we never mutate `sprites` mid-iteration.
    private final ArrayList<Sprite> pendingAdd = new ArrayList<>();
    // Timestamp of the previous game tick, used for delta-time movement
    private long lastFrameNs = System.nanoTime();
    // The original fixed tick interval (ms) that speeds were tuned for
    private static final double BASE_TICK_MS = 64.0;
    // New, faster target tick interval (ms) for smoother animation (~60fps)
    private static final int TICK_MS = 16;

    // Player health. Starts at 3; decremented when a hostile pellet touches the player.
    private int lives = 3;
    // Brief invulnerability window (ms) after taking a hit, so a single volley
    // doesn't drain all lives instantly.
    private static final int INVULN_MS = 1500;
    private int invulnTimerMs = 0;
    // Blink cadence (ms) used to flash the player while invulnerable.
    private int invulnBlinkMs = 0;

    // Player weapon: two pellets fired straight up, side by side. Fast projectiles
    // with a relatively large gap between bursts.
    private static final double PLAYER_SHOT_SPEED = 24.0;     // px per tick (upward)
    private static final double PLAYER_FIRE_INTERVAL_MS = 380.0; // time between bursts
    private static final double PLAYER_SHOT_SPREAD = 7.0;     // half-gap between barrels
    // Accumulator (ms) driving the rapid repeat-fire.
    private double playerFireTimerMs = 0.0;

    // Time after a hostile pellet first touches the bottom edge before the field
    // is cleared and enemies enter their pause phase between attack cycles.
    private static final double PELLET_BOTTOM_PAUSE_MS = 3000.0;
    // True once a pellet has touched the bottom and the 3-second countdown is running.
    // Stays true even after that pellet flies off-screen and is removed.
    private boolean pauseArmed = false;
    // Accumulator (ms) for the latched 3-second countdown after a bottom touch.
    private double bottomDwellMs = 0.0;

    // "NEXT WAVE INCOMING!" white screen pulse shown at the start of each attack
    // phase pause. Total pulse length, and the remaining time of the active pulse.
    private static final double WAVE_PULSE_MS = 900.0;
    private static final String WAVE_TEXT = "NEXT WAVE INCOMING!";
    private double wavePulseMs = 0.0;

    // Score. Awarded for successful player shots that hit an enemy (hit), and for
    // "grazing": letting a hostile pellet pass very close to the player without being
    // hit. Each graze is counted once per pellet (see Pellet.hasGrazed).
    private int score = 0;
    private static final int HIT_SCORE = 10;
    private static final int GRAZE_SCORE = 1;
    // Extra radius (px) beyond the normal collision distance that still counts as a
    // graze. A hostile pellet whose center is within (playerR + pelletR + GRAZE_MARGIN)
    // of the player, but outside the hit radius, is a graze.
    private static final int GRAZE_MARGIN = 14;

    // Game-over state. When the player runs out of lives the world freezes and a
    // "GAME OVER" overlay is shown until the player presses Enter to restart.
    private boolean gameOver = false;
    // Victory state. Set when the boss on the FINAL level is defeated: the game ends
    // and a "YOU WIN!" overlay is shown until the player presses Enter to restart.
    private boolean victory = false;
    // Level-complete state. When the current boss's health reaches zero the world
    // freezes and a "LEVEL COMPLETE" overlay is shown; pressing Enter resumes to the
    // next level (or loops back to the start after the final one).
    private boolean levelComplete = false;
    // Index of the level currently being played into `levels`.
    private int level = 0;
    private static final int STARTING_LIVES = 3;
    // The animation/game timer, held as a field so it keeps ticking to repaint the
    // game-over / level-complete overlays and resume after a restart without spawning
    // a second loop.
    private Timer gameTimer;
    // Player blueprint (constant across levels), captured via definePlayer().
    private String playerFile;
    private int playerStartX;
    private int playerStartY;
    private boolean playerShowHitbox;
    private int playerScale;
    private boolean playerAnchor;
    // The sequence of levels, each describing one boss encounter.
    private final ArrayList<Level> levels = new ArrayList<>();

    // A single level's boss encounter definition. The player sprite is shared across
    // all levels; each level varies the enemy's image, position, size, name, and
    // maximum health so difficulty ramps and the "next level" feels distinct.
    private static final class Level {
        final String enemyFile;
        final int enemyX;
        final int enemyY;
        final int enemyScale;
        final String name;
        final int maxHealth;
        final boolean rainEnabled;
        final double difficulty;
        final boolean startWithRain;
        final boolean diagonalEnabled;

        Level(String enemyFile, int enemyX, int enemyY, int enemyScale,
                String name, int maxHealth, boolean rainEnabled,
                double difficulty, boolean startWithRain, boolean diagonalEnabled) {
            this.enemyFile = enemyFile;
            this.enemyX = enemyX;
            this.enemyY = enemyY;
            this.enemyScale = enemyScale;
            this.name = name;
            this.maxHealth = maxHealth;
            this.rainEnabled = rainEnabled;
            this.difficulty = difficulty;
            this.startWithRain = startWithRain;
            this.diagonalEnabled = diagonalEnabled;
        }
    }

    public GamePanel(Color color) {
        sprites = new ArrayList<>();
        setFocusable(true);
        setBackground(color);

        // Bind movement keys through Swing key bindings (focus-independent).
        // Each key toggles a pressed-state flag; the timer reads the flags,
        // giving smooth held-key movement without the AWT text-input path.
        int[] keys = {
            KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_UP, KeyEvent.VK_DOWN,
            KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_W, KeyEvent.VK_S
        };

        InputMap pressed = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        InputMap released = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap actions = getActionMap();

        for (int key : keys) {
            pressed.put(KeyStroke.getKeyStroke(key, 0, false), "press-" + key);
            released.put(KeyStroke.getKeyStroke(key, 0, true), "release-" + key);
            actions.put("press-" + key, new SetKeyAction(key, true));
            actions.put("release-" + key, new SetKeyAction(key, false));
        }

        // Pressing Enter restarts the game after a game over.
        pressed.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0, false), "restart");
        actions.put("restart", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                restart();
            }
        });

        // Run the game loop at a higher, smoother frame rate (~60fps).
        // Movement is scaled by elapsed time so speeds match the original 64ms feel.
        gameTimer = new Timer(TICK_MS, e -> {
            long nowNs = System.nanoTime();
            double dtMs = (nowNs - lastFrameNs) / 1_000_000.0;
            lastFrameNs = nowNs;
            // dt == 1.0 means "one original 64ms tick" worth of movement.
            double dt = dtMs / BASE_TICK_MS;
            // Clamp to avoid large jumps if the loop is paused (e.g. window drag).
            if (dt > 4.0) {
                dt = 4.0;
            }

            // While the game is over, completed, or won, freeze all simulation and
            // just repaint the overlay (so it stays visible without a second loop).
            if (gameOver || levelComplete || victory) {
                repaint();
                return;
            }

            updatePlayer(dt);
            firePlayerWeapon(dtMs);
            // Let each sprite run its own per-frame logic (e.g. enemies move themselves)
            for (Sprite s : sprites) {
                s.update(dt);
            }

            // Count down the invulnerability window and test projectile collisions
            if (invulnTimerMs > 0) {
                invulnTimerMs -= (int) dtMs;
                invulnBlinkMs += (int) dtMs;
                if (invulnTimerMs < 0) {
                    invulnTimerMs = 0;
                }
            }
            checkCollisions();
            checkPlayerShotHits();
            // Track how long a pellet has been resting on the bottom edge and, after
            // 3 seconds, clear the field and start the enemies' pause phase.
            updatePauseTrigger(dtMs);
            // Tick down the active "next wave" pulse so it fades out.
            if (wavePulseMs > 0) {
                wavePulseMs -= dtMs;
                if (wavePulseMs < 0) {
                    wavePulseMs = 0;
                }
            }
            // Promote any sprites spawned during the tick into the active list
            if (!pendingAdd.isEmpty()) {
                sprites.addAll(pendingAdd);
                pendingAdd.clear();
            }
            // Remove sprites that flagged themselves dead (e.g. off-screen pellets)
            sprites.removeIf(Sprite::isDead);
            // If every enemy has been destroyed, the current encounter is over. On the
            // final level this ends the game with a victory; otherwise it shows the
            // level-complete overlay (handled by the frozen-tick branch above).
            if (!levels.isEmpty() && allEnemiesDead()) {
                if (level >= levels.size() - 1) {
                    victory = true;
                } else {
                    levelComplete = true;
                }
            }
            repaint();
        });
        gameTimer.start();
    }

    // Capture the (cross-level) player blueprint. Call once before buildWorld().
    public void definePlayer(String file, int x, int y, boolean showHitbox,
            int scale, boolean anchorBottomCenter) {
        this.playerFile = file;
        this.playerStartX = x;
        this.playerStartY = y;
        this.playerShowHitbox = showHitbox;
        this.playerScale = scale;
        this.playerAnchor = anchorBottomCenter;
    }

    // Append a boss encounter to the sequence of levels (no diagonal-rain attack).
    public void addLevel(String enemyFile, int x, int y, int scale,
            String name, int maxHealth, boolean rainEnabled,
            double difficulty, boolean startWithRain) {
        levels.add(new Level(enemyFile, x, y, scale, name, maxHealth, rainEnabled,
                difficulty, startWithRain, false));
    }

    // Append a boss encounter with the diagonal-rain attack enabled (level 3).
    public void addLevel(String enemyFile, int x, int y, int scale,
            String name, int maxHealth, boolean rainEnabled,
            double difficulty, boolean startWithRain, boolean diagonalEnabled) {
        levels.add(new Level(enemyFile, x, y, scale, name, maxHealth, rainEnabled,
                difficulty, startWithRain, diagonalEnabled));
    }

    // Build (or rebuild) the world at level 0. Resets lives and score too. Called
    // once by Main at startup, and again by restart() when starting a fresh run.
    public void buildWorld() {
        level = 0;
        score = 0;
        lives = STARTING_LIVES;
        buildLevel();
    }

    // Build the current level: clear sprites, reset transient state, and spawn a
    // fresh player and boss from the level's blueprint. Score and lives persist
    // across levels (buildLevel does NOT reset them).
    private void buildLevel() {
        if (levels.isEmpty()) {
            return;
        }
        Level lv = levels.get(level);
        sprites.clear();
        pendingAdd.clear();
        invulnTimerMs = 0;
        invulnBlinkMs = 0;
        playerFireTimerMs = 0.0;
        pauseArmed = false;
        bottomDwellMs = 0.0;
        wavePulseMs = 0.0;
        gameOver = false;
        levelComplete = false;
        victory = false;
        keysDown.clear();

        player = new PixelSprite(playerFile, playerStartX, playerStartY,
                playerShowHitbox, playerScale, playerAnchor);
        sprites.add(player);
        sprites.add(new Enemy(lv.enemyFile, lv.enemyX, lv.enemyY, lv.enemyScale,
                player, this::spawn, lv.name, lv.maxHealth, lv.rainEnabled,
                lv.difficulty, lv.startWithRain, lv.diagonalEnabled));
    }

    // Handle Enter being pressed: restart from the beginning if the player lost,
    // or advance to the next level if the current boss has been defeated. Score and
    // lives carry over between levels; both reset only on a fresh game-over restart.
    private void restart() {
        if (gameOver || victory) {
            // Both the loss and win end screens restart a brand-new run at level 1.
            buildWorld();
            repaint();
        } else if (levelComplete) {
            // Reward surviving each boss: grant one extra life before advancing.
            lives++;
            level = (level + 1) % Math.max(1, levels.size());
            buildLevel();
            repaint();
        }
    }

    // True while no living enemy remains. After the boss's health reaches zero it
    // is removed from the sprite list by removeIf; this is the signal that the
    // current level has been completed.
    private boolean allEnemiesDead() {
        for (Sprite s : sprites) {
            if (s instanceof Enemy && !s.isDead()) {
                return false;
            }
        }
        return true;
    }

    // Current level's boss name (for the level-complete overlay).
    private String currentBossName() {
        if (level >= 0 && level < levels.size()) {
            return levels.get(level).name;
        }
        return "";
    }

    // Action that adds/removes a key code from the pressed set
    private class SetKeyAction extends AbstractAction {
        private final int keyCode;
        private final boolean isDown;

        SetKeyAction(int keyCode, boolean isDown) {
            this.keyCode = keyCode;
            this.isDown = isDown;
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            if (isDown) {
                keysDown.add(keyCode);
            } else {
                keysDown.remove(keyCode);
            }
        }
    }

    // Method to add sprites to the game panel
    public void addSprite(Sprite s) {
        this.sprites.add(s);
        // First sprite added becomes the keyboard-controlled player
        if (this.player == null) {
            this.player = s;
        }
    }

    // Safe spawn entrypoint for use during a tick (e.g. by Enemy when firing).
    // Defers the actual insertion until the end of the current tick.
    public void spawn(Sprite s) {
        this.pendingAdd.add(s);
    }

    // Delete every pellet currently in the world (active and queued). Marked dead
    // so the game loop's removeIf strips them at the end of this tick; queued
    // pellets are dropped outright so they never appear. Used by the enemy to
    // clear the field at the start of each pause phase between attack cycles.
    public void clearPellets() {
        for (Sprite s : sprites) {
            if (s instanceof Pellet) {
                ((Pellet) s).markDead();
            }
        }
        pendingAdd.removeIf(s -> s instanceof Pellet);
    }

    // True if any live hostile projectile has just touched the bottom edge this tick.
    private boolean anyPelletReachedBottom() {
        for (Sprite s : sprites) {
            if (s instanceof Pellet) {
                Pellet p = (Pellet) s;
                if (p.isHostile() && !p.isDead() && p.hasReachedBottom()) {
                    return true;
                }
            }
        }
        return false;
    }

    // When a hostile pellet first touches the bottom edge, arm a 3-second countdown.
    // The countdown keeps running even after that pellet flies off-screen, and when it
    // expires we clear every pellet and start the enemies' pause phase, then re-arm
    // for the next cycle.
    private void updatePauseTrigger(double dtMs) {
        if (!pauseArmed && anyPelletReachedBottom()) {
            pauseArmed = true;
            bottomDwellMs = 0.0;
        }
        if (pauseArmed) {
            bottomDwellMs += dtMs;
            if (bottomDwellMs >= PELLET_BOTTOM_PAUSE_MS) {
                pauseArmed = false;
                bottomDwellMs = 0.0;
                clearPellets();
                for (Sprite s : sprites) {
                    if (s instanceof Enemy) {
                        ((Enemy) s).beginPause();
                    }
                }
                // Flash the "next wave" pulse as the attack phase pauses.
                wavePulseMs = WAVE_PULSE_MS;
            }
        }
    }

    // Test each hostile pellet against the player. On direct contact, decrement lives
    // and mark the pellet dead, then begin the invulnerability window. Pellets that
    // pass close but not touching count as a "graze": they award a small score bonus,
    // once per pellet. Grazing is tracked even while invulnerable, so weaving through
    // a clear wave is rewarded.
    private void checkCollisions() {
        if (player == null || lives <= 0) {
            return;
        }
        double pcx = player.getCenterX();
        double pcy = player.getCenterY();
        int playerR = PixelSprite.HITBOX_RADIUS;
        int pelletR = Pellet.getRadius();
        int combined = playerR + pelletR;
        int combinedSq = combined * combined;
        int grazeDist = combined + GRAZE_MARGIN;
        int grazeSq = grazeDist * grazeDist;

        for (Sprite s : sprites) {
            if (!(s instanceof Pellet)) {
                continue;
            }
            Pellet p = (Pellet) s;
            if (!p.isHostile() || p.isDead()) {
                continue;
            }
            double ddx = p.getX() - pcx;
            double ddy = p.getY() - pcy;
            double distSq = ddx * ddx + ddy * ddy;

            // Direct hit: only when not already invulnerable.
            if (distSq <= combinedSq && invulnTimerMs <= 0) {
                lives--;
                p.markDead();
                invulnBlinkMs = 0;
                if (lives <= 0) {
                    // Out of lives: freeze the world and show the game-over overlay.
                    gameOver = true;
                } else {
                    invulnTimerMs = INVULN_MS;
                }
                continue; // one hit per tick is enough
            }
            // Graze: within the larger radius but not hit, and not yet counted.
            if (distSq <= grazeSq && !p.hasGrazed()) {
                p.markGrazed();
                score += GRAZE_SCORE;
            }
        }
    }

    // Remove player shots that strike an enemy. Each non-hostile moving pellet is
    // tested against every enemy's displayed bounding box (padded by the pellet
    // radius); on contact the pellet is marked dead so the loop strips it next tick.
    // Enemies are not currently destroyed by these hits.
    private void checkPlayerShotHits() {
        int pelletR = Pellet.getRadius();
        for (Sprite s : sprites) {
            if (!(s instanceof Pellet) || !((Pellet) s).isPlayerShot() || s.isDead()) {
                continue;
            }
            Pellet p = (Pellet) s;
            double cx = p.getX();
            double cy = p.getY();
            for (Sprite e : sprites) {
                if (!(e instanceof Enemy) || e.isDead()) {
                    continue;
                }
                Enemy en = (Enemy) e;
                double left = en.getX() - pelletR;
                double right = en.getX() + en.getDisplayW() + pelletR;
                double top = en.getY() - pelletR;
                double bottom = en.getY() + en.getDisplayH() + pelletR;
                if (cx >= left && cx <= right && cy >= top && cy <= bottom) {
                    en.takeDamage(Enemy.HIT_DAMAGE);
                    score += HIT_SCORE;
                    p.markDead();
                    break;
                }
            }
        }
    }

    // Move the player based on currently held keys (arrows + WASD).
    // dt scales the per-tick step so speed stays constant at the higher frame rate.
    private void updatePlayer(double dt) {
        if (player == null) {
            return;
        }
        int speed = PixelSprite.getSpeed();
        double dx = 0;
        double dy = 0;

        if (keysDown.contains(KeyEvent.VK_LEFT) || keysDown.contains(KeyEvent.VK_A)) {
            dx -= speed;
        }
        if (keysDown.contains(KeyEvent.VK_RIGHT) || keysDown.contains(KeyEvent.VK_D)) {
            dx += speed;
        }
        if (keysDown.contains(KeyEvent.VK_UP) || keysDown.contains(KeyEvent.VK_W)) {
            dy -= speed;
        }
        if (keysDown.contains(KeyEvent.VK_DOWN) || keysDown.contains(KeyEvent.VK_S)) {
            dy += speed;
        }

        dx *= dt;
        dy *= dt;
        player.move(dx, dy);
    }

    // Rapidly fire two pellets straight up from the player, side by side. Player
    // shots are non-hostile so they never damage the player and do not trigger the
    // bottom-touch pause; they simply fly up and are culled off-screen.
    private void firePlayerWeapon(double dtMs) {
        if (player == null) {
            return;
        }
        playerFireTimerMs += dtMs;
        if (playerFireTimerMs < PLAYER_FIRE_INTERVAL_MS) {
            return;
        }
        playerFireTimerMs = 0.0;

        double cx = player.getCenterX();
        double top = player.getY(); // spawn just above the player's top edge
        // Two parallel barrels offset horizontally, both travelling straight up.
        spawn(new Pellet((int) (cx - PLAYER_SHOT_SPREAD), (int) top,
                0.0, -PLAYER_SHOT_SPEED, false));
        spawn(new Pellet((int) (cx + PLAYER_SHOT_SPREAD), (int) top,
                0.0, -PLAYER_SHOT_SPEED, false));
    }

    // Method that loops through all sprites and draws them every time repaint is called by the timer
    protected void paintComponent(Graphics g) {
        // This super call is required!
        super.paintComponent(g);
        // Loop through sprites and call draw on each.
        for (Sprite s : sprites) {
            // While invulnerable, blink the player by skipping every other frame.
            if (s == player && invulnTimerMs > 0 && (invulnBlinkMs / 100) % 2 == 1) {
                continue;
            }
            s.draw((Graphics2D) g, s.getX(), s.getY(), getWidth(), getHeight());
        }
        drawEnemyHealthBars((Graphics2D) g);
        drawHud((Graphics2D) g);
        drawWavePulse((Graphics2D) g);
        if (gameOver) {
            drawGameOver((Graphics2D) g);
        } else if (victory) {
            drawVictory((Graphics2D) g);
        } else if (levelComplete) {
            drawLevelComplete((Graphics2D) g);
        }
    }

    // Draw the YOU WIN overlay: a dark dim, a gold title, a completion message with
    // the final score, and a prompt to press Enter to play again. Shown after the
    // boss on the final level is defeated (victory is true).
    private void drawVictory(Graphics2D g) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        // Dim the frozen world behind the overlay.
        g2.setColor(new Color(0, 0, 0, 190));
        g2.fillRect(0, 0, w, h);

        int titleSize = Math.max(36, w / 8);
        int subSize = Math.max(16, w / 18);

        // Title "YOU WIN!".
        String title = "YOU WIN!";
        g2.setFont(new Font("SansSerif", Font.BOLD, titleSize));
        FontMetrics tfm = g2.getFontMetrics();
        int tyy = h / 2 - tfm.getDescent();
        int txx = (w - tfm.stringWidth(title)) / 2;
        g2.setColor(new Color(120, 90, 0));
        g2.drawString(title, txx + 2, tyy + 2);
        g2.setColor(new Color(255, 215, 90));
        g2.drawString(title, txx, tyy);

        // Completion + final score.
        g2.setFont(new Font("SansSerif", Font.BOLD, subSize));
        FontMetrics sfm = g2.getFontMetrics();
        String done = "All " + levels.size() + " levels cleared!";
        g2.setColor(Color.WHITE);
        g2.drawString(done, (w - sfm.stringWidth(done)) / 2, tyy + subSize + 14);
        String scoreText = "Final Score: " + score;
        g2.drawString(scoreText, (w - sfm.stringWidth(scoreText)) / 2,
                tyy + (subSize + 14) * 2);

        // Restart prompt.
        String prompt = "Press Enter to Play Again";
        FontMetrics pm = g2.getFontMetrics();
        g2.setColor(new Color(180, 220, 255));
        g2.drawString(prompt, (w - pm.stringWidth(prompt)) / 2,
                tyy + (subSize + 14) * 3);

        g2.dispose();
    }

    // Draw the LEVEL COMPLETE overlay: a dark dim, a green/gold title, the defeated
    // boss's name, the current score, and a prompt to press Enter to resume to the
    // next level. Shown while levelComplete is true.
    private void drawLevelComplete(Graphics2D g) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        // Dim the frozen world behind the overlay.
        g2.setColor(new Color(0, 0, 0, 180));
        g2.fillRect(0, 0, w, h);

        int titleSize = Math.max(30, w / 9);
        int subSize = Math.max(16, w / 18);

        // Title "LEVEL COMPLETE".
        String title = "LEVEL COMPLETE";
        g2.setFont(new Font("SansSerif", Font.BOLD, titleSize));
        FontMetrics tfm = g2.getFontMetrics();
        int tyy = h / 2 - tfm.getDescent();
        int txx = (w - tfm.stringWidth(title)) / 2;
        g2.setColor(new Color(0, 90, 30));
        g2.drawString(title, txx + 2, tyy + 2);
        g2.setColor(new Color(90, 230, 120));
        g2.drawString(title, txx, tyy);

        // Boss defeated line.
        String defeated = currentBossName() + " defeated!";
        g2.setFont(new Font("SansSerif", Font.BOLD, subSize));
        FontMetrics dfm = g2.getFontMetrics();
        g2.setColor(Color.WHITE);
        int line1 = tyy + subSize + 14;
        g2.drawString(defeated, (w - dfm.stringWidth(defeated)) / 2, line1);

        // Score.
        String scoreText = "Score: " + score;
        g2.drawString(scoreText, (w - dfm.stringWidth(scoreText)) / 2,
                line1 + subSize + 8);

        // Resume prompt.
        boolean hasNext = levels.size() > 1;
        String prompt = hasNext ? "Press Enter for Next Level" : "Press Enter to Play Again";
        FontMetrics pm = g2.getFontMetrics();
        g2.setColor(new Color(180, 220, 255));
        g2.drawString(prompt, (w - pm.stringWidth(prompt)) / 2,
                line1 + (subSize + 8) * 2);

        g2.dispose();
    }

    // Draw the GAME OVER overlay: a dark dimming fill, the title, the final score,
    // and a prompt to press Enter to restart. Shown while gameOver is true.
    private void drawGameOver(Graphics2D g) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        // Dim the frozen world behind the overlay.
        g2.setColor(new Color(0, 0, 0, 180));
        g2.fillRect(0, 0, w, h);

        int titleSize = Math.max(36, w / 8);
        int subSize = Math.max(16, w / 18);

        // Title "GAME OVER".
        String title = "GAME OVER";
        g2.setFont(new Font("SansSerif", Font.BOLD, titleSize));
        FontMetrics tfm = g2.getFontMetrics();
        int tyy = h / 2 - tfm.getDescent();
        int txx = (w - tfm.stringWidth(title)) / 2;
        g2.setColor(new Color(120, 0, 0));
        g2.drawString(title, txx + 2, tyy + 2);
        g2.setColor(new Color(255, 70, 70));
        g2.drawString(title, txx, tyy);

        // Final score.
        String scoreText = "Final Score: " + score;
        g2.setFont(new Font("SansSerif", Font.BOLD, subSize));
        FontMetrics sfm = g2.getFontMetrics();
        g2.setColor(Color.WHITE);
        g2.drawString(scoreText, (w - sfm.stringWidth(scoreText)) / 2, tyy + subSize + 14);

        // Restart prompt.
        String prompt = "Press Enter to Restart";
        FontMetrics pm = g2.getFontMetrics();
        g2.setColor(new Color(180, 220, 255));
        g2.drawString(prompt, (w - pm.stringWidth(prompt)) / 2, tyy + (subSize + 14) * 2);

        g2.dispose();
    }

    // Draw a single boss health bar pinned to the top-center of the screen. Its fill
    // reflects the combined health of all living enemies (summed health / summed max),
    // and is tinted from green (full) through yellow to red (nearly empty).
    private void drawEnemyHealthBars(Graphics2D g) {
        long totalMax = 0;
        long totalHealth = 0;
        boolean any = false;
        for (Sprite s : sprites) {
            if (s instanceof Enemy && !s.isDead()) {
                Enemy en = (Enemy) s;
                totalMax += en.getMaxHealth();
                totalHealth += en.getHealth();
                any = true;
            }
        }
        if (!any || totalMax <= 0) {
            return;
        }

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        int margin = Math.max(20, w / 10);
        int bw = w - margin * 2;
        int barH = 16;
        int bx = margin;
        int by = 14;
        double frac = (double) totalHealth / (double) totalMax;

        Graphics2D g2 = (Graphics2D) g.create();
        // Background track (empty portion).
        g2.setColor(new Color(40, 40, 40));
        g2.fillRect(bx, by, bw, barH);
        // Filled portion colored by remaining health: green -> yellow -> red.
        int r = (int) Math.round(255 * Math.min(1.0, 2.0 * (1.0 - frac)));
        int gr = (int) Math.round(255 * Math.min(1.0, 2.0 * frac));
        g2.setColor(new Color(r, gr, 40));
        int filled = (int) Math.round(bw * frac);
        g2.fillRect(bx, by, filled, barH);
        // Border.
        g2.setColor(Color.WHITE);
        g2.setStroke(new BasicStroke(1f));
        g2.drawRect(bx, by, bw, barH);
        g2.dispose();
    }

    // Draw the fading white screen pulse and "NEXT WAVE INCOMING!" banner shown at
    // the start of each attack phase pause. Intensity follows a sine envelope over
    // the pulse's lifetime so it fades in and back out.
    private void drawWavePulse(Graphics2D g) {
        if (wavePulseMs <= 0) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        // progress: 0 at the start of the pulse, 1 at the end.
        double progress = 1.0 - (wavePulseMs / WAVE_PULSE_MS);
        double envelope = Math.sin(progress * Math.PI); // 0 -> 1 -> 0

        Graphics2D g2 = (Graphics2D) g.create();

        // White screen flash.
        int flashAlpha = (int) Math.round(envelope * 110.0);
        g2.setColor(new Color(255, 255, 255, flashAlpha));
        g2.fillRect(0, 0, w, h);

        // Centered banner text, scaled with the panel.
        String text = WAVE_TEXT;
        int fontSize = Math.max(18, w / 16);
        Font font = new Font("SansSerif", Font.BOLD, fontSize);
        g2.setFont(font);
        FontMetrics fm = g2.getFontMetrics();
        int tx = (w - fm.stringWidth(text)) / 2;
        int ty = (h + fm.getAscent()) / 2;

        int textAlpha = (int) Math.round(Math.min(1.0, envelope * 1.4) * 255.0);
        // Soft dark shadow for readability over the flash.
        g2.setColor(new Color(0, 0, 0, textAlpha / 3));
        g2.drawString(text, tx + 2, ty + 2);
        g2.setColor(new Color(255, 90, 90, textAlpha));
        g2.drawString(text, tx, ty);

        g2.dispose();
    }

    // Draw the boss name and the remaining-lives counter and score in the top-left,
    // below the boss health bar.
    private void drawHud(Graphics2D g) {
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        g.drawString(enemyName(), 10, 50);
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        g.drawString("Lives: " + Math.max(0, lives), 10, 72);
        g.drawString("Score: " + score, 10, 92);
        g.drawString("Level: " + (level + 1) + "/" + levels.size(), 10, 112);
    }

    // The name of the first living enemy in the world, or an empty string if none.
    private String enemyName() {
        for (Sprite s : sprites) {
            if (s instanceof Enemy && !s.isDead()) {
                return ((Enemy) s).getName();
            }
        }
        return "";
    }

}
