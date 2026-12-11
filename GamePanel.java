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
 * @author Colin Sirait
 * @version December 11, 2026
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
    // Shotgun mode: the two extra diagonal barrels are angled this many degrees off
    // straight up (one to the left, one to the right).
    private static final double SHOTGUN_ANGLE_DEG = 28.0;
    // Accumulator (ms) driving the rapid repeat-fire.
    private double playerFireTimerMs = 0.0;
    // While true, firePlayerWeapon() also emits the two diagonal shotgun pellets.
    // Granted by the SHOTGUN powerup for POWERUP_DURATION_MS, then expires.
    private boolean shotgunActive = false;
    // Remaining time (ms) on the active shotgun mode; 0 = not active.
    private double shotgunTimerMs = 0.0;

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

    // Red screen pulse shown whenever the player loses a life. Total pulse length,
    // the remaining time of the active pulse, and the lives remaining at the moment
    // of the most recent hit (used for the "X LIVES REMAINING" banner).
    private static final double DAMAGE_PULSE_MS = 800.0;
    private double damagePulseMs = 0.0;
    private int damageLivesRemaining = 0;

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

    // Proximity damage: the closer the player is to the enemy, the more damage each
    // hit deals. Enemy.HIT_DAMAGE is the MAX (player right on top of the enemy); far
    // away, damage scales linearly down to PROX_DMG_MIN. PROX_DMG_CLOSE is the
    // distance at which you reach max damage, and PROX_DMG_FAR the distance at which
    // you're at minimum.
    private static final double PROX_DMG_CLOSE = 150.0;
    private static final double PROX_DMG_FAR = 600.0;
    private static final int PROX_DMG_MIN = 1;

    // Title screen. Shown on launch before any gameplay: the world is frozen
    // behind a dim overlay with the game title and description. Pressing Enter
    // starts (or restarts) the run. Defaults to true so the game boots into it.
    private boolean title = true;
    private static final String GAME_TITLE = "MANIC MANIA";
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

    // Damage-multiplier powerup. The boss emits one at the start of each attack
    // cycle; it falls down the screen with the pellets and, when collected, raises
    // the player's per-hit damage for a fixed duration, after which the multiplier
    // expires back to 1.0. Damage dealt is Enemy.HIT_DAMAGE * damageMultiplier.
    // damageMultiplier is a stack of 1.5x boosts.
    // How long (ms) a collected damage boost lasts before expiring.
    private static final double POWERUP_DURATION_MS = 10000.0;
    private double damageMultiplier = 1.0;
    // Remaining time (ms) on the active damage boost; 0 = no boost in effect.
    private double powerupTimerMs = 0.0;
    // A single shared duration (ms) for time-limited powerup effects (damage boost,
    // shotgun mode). Collecting a pickup starts (or refreshes) its countdown.
    // Radius (px) around the player within which the CLEANSE powerup instantly
    // removes hostile pellets on pickup.
    private static final double CLEANSE_RADIUS = 240.0;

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
        // Which attack the boss opens on (-1 = derive from startWithRain). 3 = diagonal.
        final int startPattern;
        // Spiral-specific difficulty override (0 = same as difficulty); lets a boss reuse
        // another level's spiral while keeping a harder fan.
        final double spiralDifficulty;

        Level(String enemyFile, int enemyX, int enemyY, int enemyScale,
                String name, int maxHealth, boolean rainEnabled,
                double difficulty, boolean startWithRain, boolean diagonalEnabled,
                int startPattern, double spiralDifficulty) {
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
            this.startPattern = startPattern;
            this.spiralDifficulty = spiralDifficulty;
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

        // Pressing N skips ahead to the next level.
        pressed.put(KeyStroke.getKeyStroke(KeyEvent.VK_N, 0, false), "skip-level");
        actions.put("skip-level", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                skipToNextLevel();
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

            // While the title screen, game over, level complete, or victory
            // overlay is showing, freeze all simulation and just repaint (so it
            // stays visible without a second loop).
            if (title || gameOver || levelComplete || victory) {
                // Let the "life lost" red pulse fade out behind the overlay.
                if (damagePulseMs > 0) {
                    damagePulseMs -= dtMs;
                    if (damagePulseMs < 0) {
                        damagePulseMs = 0;
                    }
                }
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
            checkPowerupPickup();
            // Reflect the active damage boost in the player-shot color.
            Pellet.setDamageBoostActive(damageMultiplier > 1.0);
            // Tick down the active damage-boost timer; when it hits zero the
            // multiplier expires back to normal.
            if (powerupTimerMs > 0) {
                powerupTimerMs -= dtMs;
                if (powerupTimerMs <= 0) {
                    powerupTimerMs = 0;
                    damageMultiplier = 1.0;
                }
            }
            // Tick down the active shotgun-mode timer; when it hits zero the extra
            // diagonal barrels stop firing.
            if (shotgunTimerMs > 0) {
                shotgunTimerMs -= dtMs;
                if (shotgunTimerMs <= 0) {
                    shotgunTimerMs = 0;
                    shotgunActive = false;
                }
            }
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
            // Tick down the active "life lost" red pulse so it fades out.
            if (damagePulseMs > 0) {
                damagePulseMs -= dtMs;
                if (damagePulseMs < 0) {
                    damagePulseMs = 0;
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
                difficulty, startWithRain, false, -1, 0.0));
    }

    // Append a boss encounter with the diagonal-rain attack enabled (level 3).
    public void addLevel(String enemyFile, int x, int y, int scale,
            String name, int maxHealth, boolean rainEnabled,
            double difficulty, boolean startWithRain, boolean diagonalEnabled) {
        levels.add(new Level(enemyFile, x, y, scale, name, maxHealth, rainEnabled,
                difficulty, startWithRain, diagonalEnabled, -1, 0.0));
    }

    // Append a boss encounter with full control, including which attack the boss opens
    // on (startPattern; -1 = derive) and a spiral-specific difficulty override
    // (spiralDifficulty; 0 = same as difficulty).
    public void addLevel(String enemyFile, int x, int y, int scale,
            String name, int maxHealth, boolean rainEnabled,
            double difficulty, boolean startWithRain, boolean diagonalEnabled,
            int startPattern, double spiralDifficulty) {
        levels.add(new Level(enemyFile, x, y, scale, name, maxHealth, rainEnabled,
                difficulty, startWithRain, diagonalEnabled, startPattern,
                spiralDifficulty));
    }

    // Build (or rebuild) the world at level 0. Resets lives and score too. Called
    // once by Main at startup, and again by restart() when starting a fresh run.
    public void buildWorld() {
        level = 0;
        score = 0;
        lives = STARTING_LIVES;
        damageMultiplier = 1.0;
        powerupTimerMs = 0.0;
        shotgunActive = false;
        shotgunTimerMs = 0.0;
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
        setBackground(levelBgColor());
        sprites.clear();
        pendingAdd.clear();
        invulnTimerMs = 0;
        invulnBlinkMs = 0;
        playerFireTimerMs = 0.0;
        pauseArmed = false;
        bottomDwellMs = 0.0;
        wavePulseMs = 0.0;
        damagePulseMs = 0.0;
        damageLivesRemaining = 0;
        damageMultiplier = 1.0;
        powerupTimerMs = 0.0;
        shotgunActive = false;
        shotgunTimerMs = 0.0;
        gameOver = false;
        levelComplete = false;
        victory = false;
        keysDown.clear();

        PixelSprite ps = new PixelSprite(playerFile, playerStartX, playerStartY,
                playerShowHitbox, playerScale, playerAnchor);
        // Give the player a 2-frame idle cycle (sprites/player1.png, player2.png).
        ps.setAnimationFrames(PixelSprite.loadFrames("sprites/player", ".png", 2));
        player = ps;
        sprites.add(player);
        sprites.add(new Enemy(lv.enemyFile, lv.enemyX, lv.enemyY, lv.enemyScale,
                player, this::spawn, lv.name, lv.maxHealth, lv.rainEnabled,
                lv.difficulty, lv.startWithRain, lv.diagonalEnabled, lv.startPattern,
                lv.spiralDifficulty));
    }

    // Handle Enter being pressed: restart from the beginning if the player lost,
    // or advance to the next level if the current boss has been defeated. Score and
    // lives carry over between levels; both reset only on a fresh game-over restart.
    private void restart() {
        if (title) {
            // Enter on the title screen begins a fresh run.
            title = false;
            buildWorld();
            repaint();
            return;
        }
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

    // Skip ahead to the next level (N key). Advances exactly like beating the
    // current boss, but without the bonus-life reward. On the final level,
    // skipping triggers the victory screen (matching the normal win flow)
    // rather than wrapping back to the start. Does nothing on the game-over
    // / victory screens.
    private void skipToNextLevel() {
        if (title || gameOver || victory) {
            return;
        }
        if (level >= levels.size() - 1) {
            // Skipping off the last level is equivalent to finishing the game.
            victory = true;
            repaint();
        } else {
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
                // Fire the red "life lost" pulse with the updated lives count.
                damagePulseMs = DAMAGE_PULSE_MS;
                damageLivesRemaining = lives;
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
                    en.takeDamage(proximityDamage(en));
                    score += HIT_SCORE;
                    p.markDead();
                    break;
                }
            }
        }
    }

    // Collect any powerups the player has touched. Picking up a damage-multiplier
    // powerup raises damageMultiplier for POWERUP_DURATION_MS.
    private void checkPowerupPickup() {
        if (player == null) {
            return;
        }
        double pcx = player.getCenterX();
        double pcy = player.getCenterY();
        int radius = PowerUp.RADIUS + PixelSprite.HITBOX_RADIUS;
        int radiusSq = radius * radius;
        for (Sprite s : sprites) {
            if (!(s instanceof PowerUp) || s.isDead()) {
                continue;
            }
            PowerUp pu = (PowerUp) s;
            double dx = pu.getCenterX() - pcx;
            double dy = pu.getCenterY() - pcy;
            if (dx * dx + dy * dy <= radiusSq) {
                switch (pu.getKind()) {
                    case SHOTGUN:
                        // Shotgun mode: fire two extra diagonal pellets for a while.
                        shotgunActive = true;
                        shotgunTimerMs = POWERUP_DURATION_MS;
                        break;
                    case CLEANSE:
                        // Cleanse: instantly clear hostile pellets near the player.
                        cleansePellets(pcx, pcy);
                        break;
                    case DAMAGE:
                    default:
                        // Damage boost: raise per-hit damage for a while.
                        damageMultiplier = Math.max(1.0,
                                damageMultiplier * PowerUp.DAMAGE_MULTIPLIER);
                        powerupTimerMs = POWERUP_DURATION_MS;
                        break;
                }
                pu.markDead();
            }
        }
    }

    // Instantly remove hostile pellets within CLEANSE_RADIUS of the player,
    // clearing obstacles around the player on CLEANSE powerup pickup.
    private void cleansePellets(double pcx, double pcy) {
        double rSq = CLEANSE_RADIUS * CLEANSE_RADIUS;
        for (Sprite s : sprites) {
            if (s instanceof Pellet && !s.isDead()) {
                Pellet p = (Pellet) s;
                if (!p.isHostile()) {
                    continue;
                }
                double dx = p.getCenterX() - pcx;
                double dy = p.getCenterY() - pcy;
                if (dx * dx + dy * dy <= rSq) {
                    p.markDead();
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
        // Shotgun mode: two extra barrels angled diagonally upward (left and right),
        // giving a wider spread. Only active while the shotgun powerup is in effect.
        if (shotgunActive) {
            double a = Math.toRadians(SHOTGUN_ANGLE_DEG);
            double diagVx = Math.sin(a) * PLAYER_SHOT_SPEED;
            double diagVy = Math.cos(a) * PLAYER_SHOT_SPEED;
            spawn(new Pellet((int) (cx - PLAYER_SHOT_SPREAD), (int) top,
                    -diagVx, -diagVy, false));
            spawn(new Pellet((int) (cx + PLAYER_SHOT_SPREAD), (int) top,
                    diagVx, -diagVy, false));
        }
    }

    // Method that loops through all sprites and draws them every time repaint is called by the timer
    protected void paintComponent(Graphics g) {
        // This super call is required!
        super.paintComponent(g);
        // Title screen: draw only the overlay and stop.
        if (title) {
            drawTitleScreen((Graphics2D) g);
            return;
        }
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
        drawDamagePulse((Graphics2D) g);
        if (gameOver) {
            drawGameOver((Graphics2D) g);
        } else if (victory) {
            drawVictory((Graphics2D) g);
        } else if (levelComplete) {
            drawLevelComplete((Graphics2D) g);
        }
    }

    // Draw the title screen: a dim overlay over the frozen world, the game title,
    // a short description of what the game is, the controls, and a prompt to press
    // Enter to start. Shown while title is true (before the first run).
    private void drawTitleScreen(Graphics2D g) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        // Dim the world behind the overlay.
        g2.setColor(new Color(0, 0, 0, 200));
        g2.fillRect(0, 0, w, h);

        // Horizontal margin the title is guaranteed to respect.
        int margin = Math.max(24, w / 12);
        int descSize = Math.max(14, w / 24);

        // Title "MANIC MANIA" near the top third.
        String title = GAME_TITLE;
        // Start with a modest size, then clamp it down so the title fits within
        // the panel minus the margin on each side.
        int titleSize = Math.max(24, w / 9);
        g2.setFont(new Font("SansSerif", Font.BOLD, titleSize));
        FontMetrics tfm = g2.getFontMetrics();
        int maxW = w - margin * 2;
        while (titleSize > 10 && tfm.stringWidth(title) > maxW) {
            titleSize--;
            g2.setFont(new Font("SansSerif", Font.BOLD, titleSize));
            tfm = g2.getFontMetrics();
        }
        int tyy = (int) (h * 0.22);
        int txx = (w - tfm.stringWidth(title)) / 2;
        g2.setColor(new Color(120, 0, 0));
        g2.drawString(title, txx + 3, tyy + 40);
        g2.setColor(new Color(255, 70, 70));
        g2.drawString(title, txx, tyy + 37);

        // Description + controls, centered below the title.
        g2.setFont(new Font("SansSerif", Font.BOLD, descSize));
        FontMetrics dfm = g2.getFontMetrics();
        String[] desc = {
            "A Bullet Hell Boss Rush",
            "Move:  WASD  or  Arrow Keys",
            "Weave to line your shots up on the boss.",
            "The closer you are, the more damage you do!",
            "Each level gives you an extra life!",
            "Powerups:",
            "  [SG] Shotgun - pellets spray outward",
            "  [CLR] Clear - wipes nearby bullets",
            "  [1.5x] Damage - big damage multiplier",
            "3 bosses. Tighter gaps and different", "attack paterns for each stage.", "Survive & destroy!",
        };
        int dy = tyy + tfm.getAscent() + 30;
        g2.setColor(Color.WHITE);
        for (String line : desc) {
            if (!line.isEmpty()) {
                g2.drawString(line, (w - dfm.stringWidth(line)) / 2, dy);
            }
            dy += descSize + 5;
        }

        // Start prompt, pulsing in brightness at the bottom third.
        String prompt = "Press Enter to Start";
        int promptSize = Math.max(18, w / 14);
        g2.setFont(new Font("SansSerif", Font.BOLD, promptSize));
        FontMetrics pm = g2.getFontMetrics();
        double pulse = (Math.sin(System.currentTimeMillis() / 400.0) + 1.0) / 2.0; // 0..1
        int alpha = (int) Math.round(140 + 115 * pulse);
        g2.setColor(new Color(180, 220, 255, alpha));
        g2.drawString(prompt, (w - pm.stringWidth(prompt)) / 2, (int) (h * 0.78));

        g2.dispose();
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

    // Draw the fading red screen pulse and "[X] LIVES REMAINING" banner shown when
    // the player loses a life. Intensity follows a sine envelope over the pulse's
    // lifetime so it fades in and back out.
    private void drawDamagePulse(Graphics2D g) {
        if (damagePulseMs <= 0) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        // progress: 0 at the start of the pulse, 1 at the end.
        double progress = 1.0 - (damagePulseMs / DAMAGE_PULSE_MS);
        double envelope = Math.sin(progress * Math.PI); // 0 -> 1 -> 0

        Graphics2D g2 = (Graphics2D) g.create();

        // Red screen flash.
        int flashAlpha = (int) Math.round(envelope * 120.0);
        g2.setColor(new Color(255, 0, 0, flashAlpha));
        g2.fillRect(0, 0, w, h);

        // Centered banner text, scaled with the panel.
        String text = "";
        if (damageLivesRemaining == 1) {
            text = damageLivesRemaining + " LIFE REMAINING";
        } else {
            text = damageLivesRemaining + " LIVES REMAINING";
        }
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
        g2.setColor(new Color(255, 60, 60, textAlpha));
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
        drawScore(g);
        drawDamageBar(g);
        drawPowerupTimer(g);
    }

    // Draw the score, right-aligned in the top-right corner.
    private void drawScore(Graphics2D g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setColor(Color.WHITE);
        g2.setFont(new Font("SansSerif", Font.BOLD, 16));
        FontMetrics fm = g2.getFontMetrics();
        String text = "Score: " + score;
        g2.drawString(text, getWidth() - 10 - fm.stringWidth(text), 50);
        g2.dispose();
    }

    // Draw the proximity-damage bar: shows how much damage the next hit will deal
    // based on how close the player currently is to the enemy. The fill runs from
    // green (min damage, far away) to red (max damage, right on top of the enemy).
    // Positioned in the top-right, just below the score.
    private void drawDamageBar(Graphics2D g) {
        int max = (int) Math.round(Enemy.HIT_DAMAGE * damageMultiplier);
        if (max <= 0) {
            return;
        }
        int dmg = proximityDamage();
        double frac = (double) dmg / max;

        int barW = 120;
        int barH = 12;
        int barX = getWidth() - 10 - barW; // right-aligned
        int barY = 60; // aligns the bar's vertical center with the lives counter (baseline y=72)

        Graphics2D g2 = (Graphics2D) g.create();
        // Label, right-aligned below the bar.
        g2.setColor(Color.WHITE);
        g2.setFont(new Font("SansSerif", Font.BOLD, 14));
        FontMetrics fm = g2.getFontMetrics();
        int textY = barY + barH + 14;
        g2.drawString("DMG " + dmg, barX + barW - fm.stringWidth("DMG " + dmg), textY);
        // Background track (empty portion).
        g2.setColor(new Color(40, 40, 40));
        g2.fillRect(barX, barY, barW, barH);
        // Filled portion colored by current damage: green -> red.
        int r = (int) Math.round(80 + 175 * frac);
        int gr = (int) Math.round(200 - 160 * frac);
        g2.setColor(new Color(r, gr, 40));
        g2.fillRect(barX, barY, (int) Math.round(barW * frac), barH);
        // Border.
        g2.setColor(Color.WHITE);
        g2.setStroke(new BasicStroke(1f));
        g2.drawRect(barX, barY, barW, barH);
        g2.dispose();
    }

    // While a timed powerup is active, show its countdown right-aligned just to
    // the left of the damage bar. The damage boost is gold; the shotgun mode is
    // battery blue. Both can be active at once and are shown on separate lines.
    private void drawPowerupTimer(Graphics2D g) {
        boolean damageUp = powerupTimerMs > 0;
        boolean shotgunUp = shotgunTimerMs > 0;
        if (!damageUp && !shotgunUp) {
            return;
        }
        int barW = 120;
        int barH = 12;
        int barX = getWidth() - 10 - barW;
        int barY = 60; // matches drawDamageBar's bar position

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setFont(new Font("SansSerif", Font.BOLD, 14));
        FontMetrics fm = g2.getFontMetrics();
        int ty = barY + (barH + fm.getAscent() - fm.getDescent()) / 2;

        // Damage boost on the bar's row (gold); shotgun stacked just below it.
        if (damageUp) {
            long seconds = (long) Math.ceil(powerupTimerMs / 1000.0);
            String text = PowerUp.DAMAGE_MULTIPLIER + "x " + seconds + "s";
            g2.setColor(new Color(255, 200, 0));
            int tx = barX - 8 - fm.stringWidth(text);
            g2.drawString(text, tx, ty);
        }
        if (shotgunUp) {
            long seconds = (long) Math.ceil(shotgunTimerMs / 1000.0);
            String text = "SG " + seconds + "s";
            g2.setColor(new Color(0, 127, 255));
            int tx = barX - 8 - fm.stringWidth(text);
            g2.drawString(text, tx, ty + 16);
        }
        g2.dispose();
    }

    // Background color for the current level. Each arena gets its own dark tint:
    // teal (Spiral Maiden), green (Emerald Queen), purple (Storm Sweeper).
    private Color levelBgColor() {
        switch (level) {
            case 0:
                return new Color(0x0b, 0x1f, 0x2a); // dark teal
            case 1:
                return new Color(0x0b, 0x24, 0x12); // dark green
            case 2:
                return new Color(0x18, 0x0b, 0x24); // dark purple
            default:
                return Color.BLACK;
        }
    }

    // 0..1 closeness fraction for a given enemy (1 = max damage, 0 = min damage).
    // Derived from the player-to-enemy-center distance: at/below PROX_DMG_CLOSE it is
    // 1; at/above PROX_DMG_FAR it is 0; linear in between.
    private double proximityFraction(Enemy en) {
        if (player == null) {
            return 0.0;
        }
        double cx = player.getCenterX();
        double cy = player.getCenterY();
        double ex = en.getX() + en.getDisplayW() / 2.0;
        double ey = en.getY() + en.getDisplayH() / 2.0;
        double d = Math.hypot(cx - ex, cy - ey);
        double t = (PROX_DMG_FAR - d) / (PROX_DMG_FAR - PROX_DMG_CLOSE);
        return Math.max(0.0, Math.min(1.0, t));
    }

    // 0..1 closeness fraction against the first living enemy, or 0 if none. Used by
    // the HUD damage bar (there is only ever one boss per level).
    private double proximityFraction() {
        for (Sprite s : sprites) {
            if (s instanceof Enemy && !s.isDead()) {
                return proximityFraction((Enemy) s);
            }
        }
        return 0.0;
    }

    // Damage a single hit deals for a specific enemy, scaled by proximity and by
    // the active damage multiplier (from collected powerups).
    private int proximityDamage(Enemy en) {
        double frac = proximityFraction(en);
        int max = Enemy.HIT_DAMAGE;
        double base = PROX_DMG_MIN + frac * (max - PROX_DMG_MIN);
        return (int) Math.round(base * damageMultiplier);
    }

    // Damage a single hit deals against the first living enemy (for the HUD bar).
    private int proximityDamage() {
        double frac = proximityFraction();
        int max = Enemy.HIT_DAMAGE;
        double base = PROX_DMG_MIN + frac * (max - PROX_DMG_MIN);
        return (int) Math.round(base * damageMultiplier);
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
