import java.util.Random;

/**
 * Enemy class
 * A PixelSprite that moves on its own: drifting mostly horizontally with a
 * gentle vertical bob while staying near the top of the screen. Periodically
 * fires one of two attack patterns at random:
 *   - An aimed fan of pellets centered on the player's current position.
 *   - A rotating spiral stream of pellets (omni-directional).
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

class Enemy extends PixelSprite {

    // Per-tick velocity. Horizontal is intentionally larger than vertical.
    private double vx;
    private double vy;

    // Vertical band (fraction of frame height) the enemy stays within, near the top.
    private static final double TOP_MIN = 0.03;
    private static final double TOP_MAX = 0.11;

    // Pixels the enemy keeps between itself and the side walls before turning.
    private static final int SIDE_MARGIN = 40;

    // Common pellet config
    private static final double PELLET_SPEED = 7.0; // px per tick (much faster)

    // Aimed-fan config
    private static final int FAN_PELLET_COUNT = 5;     // number of pellets per volley
    private static final double FAN_SPREAD_DEG = 60;   // total angular spread of the fan
    private static final int FAN_SHOTS = 5;            // volleys fired per fan cycle
    private static final int FAN_CYCLES = 2;           // number of fan cycles per attack
    private static final double FAN_SHOT_INTERVAL_MS = 350.0; // time between volleys
    private static final double FAN_CYCLE_PAUSE_MS = 600.0;   // extra gap between cycles

    // Spiral config
    //
    // The spiral must keep emitting for at least as long as a pellet takes to reach
    // the player from the enemy (a few hundred px at ~110 px/s, i.e. several seconds).
    // Otherwise the burst ends before its arms sweep across a stationary player,
    // leaving a permanent safe corridor. We therefore use many steps over a longer
    // duration, plus more arms, so the dense ring of pellets keeps crossing every
    // angle and forces the player to keep moving.
    private static final int SPIRAL_PELLETS = 50;        // emission steps per spiral attack
    private static final double SPIRAL_STEP_MS = 85.0;   // time between spiral emissions
    private static final double SPIRAL_STEP_ROTATION = 0.45; // radians rotated per step
    private static final int SPIRAL_ARMS = 3;            // evenly-spaced arms (pellets per step)

    // Rain config ("rains down a ton of pellets vertically at the player").
    //
    // The boss sprinkles a wide, loose curtain of pellets that fall straight down from
    // near its height. Rather than fixed evenly-spaced columns (which form an
    // impossible solid wall), each wave scatters RAIN_PER_WAVE pellets at RANDOM
    // horizontal positions and with RANDOM fall speeds between RAIN_SPEED_MIN and
    // RAIN_SPEED_MAX. The randomness leaves shifting gaps the player can weave through,
    // and the varied speeds mean some pellets arrive early and some late, so timing and
    // positioning matter more than brute-finding a single safe lane.
    private static final int RAIN_PER_WAVE = 4;        // pellets dropped each wave
    private static final int RAIN_WAVES = 22;          // waves per rain attack
    private static final double RAIN_STEP_MS = 150.0;  // time between waves
    private static final double RAIN_SPEED_MIN = 4.5;  // slowest falling pellet
    private static final double RAIN_SPEED_MAX = 9.0;  // fastest falling pellet
    // Margin (px) kept clear of the left/right walls when scattering spawn x.
    private static final int RAIN_SIDE_MARGIN = 8;

    // Diagonal rain (level 3): two interleaved curtains of pellets that sweep from the
    // top of the screen down at +45 and -45 degrees (screen angles), crossing into an
    // X. Each wave drops one stream of each direction. The component speed (cos/sin of
    // 45deg) is DIAGONAL_SPEED / sqrt(2), so the overall projectile speed matches
    // DIAGONAL_SPEED.
    private static final int DIAG_PER_WAVE = 4;          // pellets per stream per wave
    private static final int DIAG_WAVES = 16;            // waves per diagonal attack
    private static final double DIAG_STEP_MS = 180.0;    // time between waves
    private static final double DIAG_SPEED = 7.5;        // total projectile speed

    // Length (ms) of the pause between attack cycles. The pause itself is
    // triggered externally by GamePanel once a hostile pellet has rested on the
    // bottom of the screen for 3 seconds and the field has just been cleared.
    private static final double PAUSE_MS = 700.0;

    // Reference to the player sprite for aiming, plus a hook to spawn new sprites.
    private final Sprite player;
    private final SpriteSpawner spawner;

    // Attack-cycle state: the enemy fires (attacking) until GamePanel ends the
    // cycle via beginPause(), then waits PAUSE_MS before firing again.
    private boolean attacking = false;
    private boolean pausing = false;
    private double pauseTimer = 0.0;

    // Spiral runtime state.
    private boolean spiralActive = false;
    private int spiralStep = 0;
    private double spiralTime = 0.0;
    private double spiralBaseAngle = 0.0;

    // Aimed-fan runtime state (the fan fires several re-aimed volleys over time).
    private boolean fanActive = false;
    private int fanShot = 0;
    private double fanTime = 0.0;

    // Rain runtime state (a vertical curtain of pellets dropped across the width).
    private boolean rainActive = false;
    private int rainWave = 0;
    private double rainTime = 0.0;

    // Diagonal-rain runtime state (two crossed curtains sweeping down at +/-45 deg).
    private boolean diagonalActive = false;
    private int diagonalWave = 0;
    private double diagonalTime = 0.0;

    // Used for picking the spiral's starting angle.
    private final Random rng = new Random();

    // Cycles attack patterns cycle-to-cycle. Index 0 = fan, 1 = spiral, 2 = rain,
    // 3 = diagonal rain. The cycle length grows with the move-set: 2 (fan/spiral) when
    // only the basics are enabled, 3 when rain is added, and 4 when diagonal rain is
    // added. Using a plain int avoids any extra imports.
    private int patternIdx = 0;
    private final boolean rainEnabled;
    // When true the boss also cycles a diagonal-rain attack (level 3). It implies
    // rainEnabled so the vertical curtain and the crossed curtains share the cycle.
    private final boolean diagonalEnabled;

    // Difficulty scalar (>= 1.0) that hardens the fan and spiral attacks for later
    // levels: more fan pellets, faster volley/emission cadence, and more spiral arms.
    // Effective per-instance copies of the relevant base constants, derived below so
    // the same attack code works for every level, just denser/quicker at higher values.
    private final int effFanPellets;
    private final double effFanInterval;
    private final int effSpiralArms;
    private final int effSpiralSteps;
    private final double effSpiralStepMs;

    // Health system. The enemy starts at full health; each player shot that hits
    // removes HIT_DAMAGE. The health bar (drawn by GamePanel) reflects the current
    // fraction, and the enemy is removed from the game once health reaches zero.
    // Max health is per-instance so different levels can use tougher bosses.
    public static final int HIT_DAMAGE = 5;
    private final int maxHealth;
    private int health;

    // Display name shown in the HUD (top-left) as the boss health-bar label.
    private final String name;

    public String getName() {
        return name;
    }

    public Enemy(String filename, int x, int y, int scale, Sprite player,
            SpriteSpawner spawner) {
        this(filename, x, y, scale, player, spawner, "Spiral Maiden", 100, false,
                1.0, false, false);
    }

    // Constructor without the rain flag (rain disabled): kept for the level-1 boss.
    public Enemy(String filename, int x, int y, int scale, Sprite player,
            SpriteSpawner spawner, String name, int maxHealth) {
        this(filename, x, y, scale, player, spawner, name, maxHealth, false, 1.0,
                false, false);
    }

    // Constructor without difficulty/starting-pattern control: rain-enabled flag only.
    public Enemy(String filename, int x, int y, int scale, Sprite player,
            SpriteSpawner spawner, String name, int maxHealth, boolean rainEnabled) {
        this(filename, x, y, scale, player, spawner, name, maxHealth, rainEnabled,
                1.0, false, false);
    }

    // Constructor without the diagonal-rain move-set control.
    public Enemy(String filename, int x, int y, int scale, Sprite player,
            SpriteSpawner spawner, String name, int maxHealth, boolean rainEnabled,
            double difficulty, boolean startWithRain) {
        this(filename, x, y, scale, player, spawner, name, maxHealth, rainEnabled,
                difficulty, startWithRain, false);
    }

    // Full constructor. Beyond identity/toughness/move-set it also takes a difficulty
    // scalar (>= 1.0) that hardens the fan and spiral attacks, a startWithRain flag
    // that makes a rain-enabled boss open with the rain attack instead of the fan, and
    // a diagonalEnabled flag that adds the crossed diagonal-rain attack (level 3).
    public Enemy(String filename, int x, int y, int scale, Sprite player,
            SpriteSpawner spawner, String name, int maxHealth, boolean rainEnabled,
            double difficulty, boolean startWithRain, boolean diagonalEnabled) {
        super(filename, x, y, false, scale);
        // Slow movement: a few pixels per tick, more horizontal than vertical.
        this.vx = 1.5;
        this.vy = 0.6;
        this.player = player;
        this.spawner = spawner;
        this.name = name;
        this.maxHealth = maxHealth;
        this.health = maxHealth;
        // Enabling diagonal rain implies rain so the curtains share the cycle cleanly.
        this.rainEnabled = rainEnabled || diagonalEnabled;
        this.diagonalEnabled = diagonalEnabled;
        // Clamp difficulty to at least 1.0 so later scalars only ever increase density.
        double d = Math.max(1.0, difficulty);
        // Fan: more pellets per volley and a shorter gap between volleys.
        this.effFanPellets = FAN_PELLET_COUNT + (int) Math.round((d - 1.0) * 3.0);
        this.effFanInterval = Math.max(120.0, FAN_SHOT_INTERVAL_MS / d);
        // Spiral: more arms (denser ring) and faster emission steps.
        this.effSpiralArms = SPIRAL_ARMS + (int) Math.round((d - 1.0) * 2.0);
        this.effSpiralSteps = SPIRAL_PELLETS;
        this.effSpiralStepMs = Math.max(30.0, SPIRAL_STEP_MS / d);
        // A rain-enabled boss may start on the rain attack (pattern index 2).
        if (startWithRain && rainEnabled) {
            this.patternIdx = 2;
        }
    }

    // Apply damage from a player shot. Clamped at zero so the health bar never goes
    // negative and repeated hits past death are harmless.
    public void takeDamage(int amount) {
        health -= amount;
        if (health < 0) {
            health = 0;
        }
    }

    // Remaining health, and the same value as a 0..1 fraction for the health bar.
    public int getHealth() {
        return health;
    }

    public int getMaxHealth() {
        return maxHealth;
    }

    public double getHealthFraction() {
        return (double) health / (double) maxHealth;
    }

    // The enemy is removed from the game once its health is fully depleted.
    @Override
    public boolean isDead() {
        return health <= 0;
    }

    // End the current attack cycle and begin the pause phase. GamePanel calls this
    // after it has cleared the field (triggered by a pellet resting on the bottom
    // of the screen for 3 seconds). Idempotent while already pausing.
    public void beginPause() {
        if (pausing) {
            return;
        }
        attacking = false;
        pausing = true;
        pauseTimer = 0.0;
        // Stop any in-progress emissions so nothing fires during the pause.
        spiralActive = false;
        fanActive = false;
        rainActive = false;
        diagonalActive = false;
    }

    // Called by the game loop each tick to move the enemy and run its attacks.
    // dt scales the step so speed stays constant regardless of the frame rate.
    @Override
    public void update(double dt) {
        // Before the first draw we don't know the frame or sprite size, so skip.
        if (frameW <= 0 || displayW <= 0) {
            return;
        }

        x += vx * dt;
        y += vy * dt;

        // Turn around before reaching the side walls, staying a margin away.
        if (x < SIDE_MARGIN) {
            x = SIDE_MARGIN;
            vx = -vx;
        } else if (x > frameW - displayW - SIDE_MARGIN) {
            x = frameW - displayW - SIDE_MARGIN;
            vx = -vx;
        }

        // Keep the enemy near the top by bouncing within the top band.
        double topMin = frameH * TOP_MIN;
        double topMax = frameH * TOP_MAX;
        if (y < topMin) {
            y = topMin;
            vy = -vy;
        } else if (y > topMax) {
            y = topMax;
            vy = -vy;
        }

        // Convert dt (in units of the original 64ms tick) back to milliseconds.
        double dtMs = dt * 64.0;

        // Advance an in-progress spiral if one is active.
        if (spiralActive) {
            advanceSpiral(dtMs);
        }
        // Advance an in-progress multi-volley fan if one is active.
        if (fanActive) {
            advanceFan(dtMs);
        }
        // Advance an in-progress rain curtain if one is active.
        if (rainActive) {
            advanceRain(dtMs);
        }
        // Advance an in-progress diagonal-rain curtain if one is active.
        if (diagonalActive) {
            advanceDiagonal(dtMs);
        }

        // Attack cycle phases. In ATTACK we have already fired (the fan is a
        // single volley and the spiral advances above); we hold here until
        // GamePanel ends the cycle via beginPause(). In PAUSE we wait PAUSE_MS,
        // then start the next attack. beginPause() is called by GamePanel once a
        // hostile pellet has rested on the bottom of the screen for 3 seconds and
        // the field has been cleared.
        if (pausing) {
            pauseTimer += dtMs;
            if (pauseTimer >= PAUSE_MS) {
                pausing = false;
                pauseTimer = 0.0;
                startAttack();
            }
        } else if (!attacking) {
            // Initial state: begin the first attack cycle.
            startAttack();
        }
    }

    // Begin a new attack: pick a pattern and fire once.
    private void startAttack() {
        attacking = true;
        chooseAttack();
    }

    // Cycle through the boss's enabled attack patterns, one per attack cycle.
    // Order is fan -> spiral -> (rain, if enabled) -> (diagonal, if enabled), wrapping
    // around. The cycle length is 2 for the basic move-set, 3 when rain is enabled,
    // and 4 when diagonal rain is enabled, so level-1 bosses keep the original
    // fan/spiral alternation while later bosses weave in the extra curtains.
    private void chooseAttack() {
        int cycleLen = diagonalEnabled ? 4 : (rainEnabled ? 3 : 2);
        if (patternIdx == 0) {
            startFan();
        } else if (patternIdx == 1) {
            startSpiral();
        } else if (patternIdx == 2) {
            startRain();
        } else {
            startDiagonal();
        }
        patternIdx = (patternIdx + 1) % cycleLen;
    }

    // Begin a new fan attack. The fan fires FAN_SHOTS volleys over time in
    // advanceFan(), each re-aimed at the player's current position.
    private void startFan() {
        fanActive = true;
        fanShot = 0;
        fanTime = effFanInterval; // fire the first volley immediately
    }

    // Emit the next fan volley on a fixed cadence, re-aiming each time at the player.
    // The fan fires FAN_SHOTS volleys per cycle for FAN_CYCLES cycles, with an extra
    // FAN_CYCLE_PAUSE_MS gap between consecutive cycles.
    private void advanceFan(double dtMs) {
        fanTime += dtMs;
        int totalShots = FAN_SHOTS * FAN_CYCLES;
        while (fanShot < totalShots) {
            // At a cycle boundary (and not before the very first volley) wait the
            // normal interval plus the extra inter-cycle pause.
            boolean cycleBoundary = fanShot > 0 && fanShot % FAN_SHOTS == 0;
            double needed = cycleBoundary
                    ? effFanInterval + FAN_CYCLE_PAUSE_MS
                    : effFanInterval;
            if (fanTime < needed) {
                break;
            }
            fanTime -= needed;
            fireAimedFan();
            fanShot++;
        }
        if (fanShot >= totalShots) {
            fanActive = false;
        }
    }

    // Emit a single symmetric volley of pellets aimed from the enemy center at the player.
    private void fireAimedFan() {
        if (player == null || spawner == null) {
            return;
        }
        double ex = getCenterX();
        double ey = getCenterY();
        double px = player.getCenterX();
        double py = player.getCenterY();

        double dx = px - ex;
        double dy = py - ey;
        double dist = Math.hypot(dx, dy);
        if (dist < 1.0) {
            return;
        }
        double baseAngle = Math.atan2(dy, dx);
        double spread = Math.toRadians(FAN_SPREAD_DEG);

        for (int i = 0; i < effFanPellets; i++) {
            // Evenly distribute across the fan, centered on baseAngle.
            double t = (effFanPellets == 1) ? 0.0
                    : (2.0 * i / (effFanPellets - 1)) - 1.0; // -1 .. 1
            double angle = baseAngle + t * (spread / 2.0);
            double pvx = Math.cos(angle) * PELLET_SPEED;
            double pvy = Math.sin(angle) * PELLET_SPEED;
            spawner.spawn(new Pellet((int) ex, (int) ey, pvx, pvy, true));
        }
    }

    // Begin a new spiral attack. Emits are staggered over time in advanceSpiral().
    private void startSpiral() {
        if (spawner == null) {
            return;
        }
        spiralActive = true;
        spiralStep = 0;
        spiralTime = 0.0;
        // Randomize the starting angle so successive spirals aren't identical.
        spiralBaseAngle = rng.nextDouble() * Math.PI * 2.0;
    }

    // Emit spiral pellets at a fixed cadence as a multi-arm spiral: each step fires
    // SPIRAL_ARMS evenly-spaced pellets, and the whole set rotates each step so the
    // trails of outward-flying pellets trace several interleaved spiral arms.
    //
    // To avoid leaving wide persistent gaps (which let the player stand still), every
    // other emission step is offset by half the inter-arm angle. Consecutive rings
    // then fill each other's gaps, weaving a denser field that forces the player to
    // keep moving to find openings.
    private void advanceSpiral(double dtMs) {
        spiralTime += dtMs;
        double armSpacing = 2.0 * Math.PI / effSpiralArms;
        while (spiralTime >= effSpiralStepMs && spiralStep < effSpiralSteps) {
            spiralTime -= effSpiralStepMs;
            double ex = getCenterX();
            double ey = getCenterY();
            double baseAngle = spiralBaseAngle + spiralStep * SPIRAL_STEP_ROTATION;
            // Alternate full/intermediate rings to interleave and close the gaps.
            double intermediate = (spiralStep % 2 == 1) ? armSpacing / 2.0 : 0.0;
            for (int a = 0; a < effSpiralArms; a++) {
                double angle = baseAngle + intermediate + a * armSpacing;
                double pvx = Math.cos(angle) * PELLET_SPEED;
                double pvy = Math.sin(angle) * PELLET_SPEED;
                spawner.spawn(new Pellet((int) ex, (int) ey, pvx, pvy, true));
            }
            spiralStep++;
        }
        if (spiralStep >= effSpiralSteps) {
            spiralActive = false;
        }
    }

    // Begin a new rain attack: a scattered curtain of pellets dropped across the width.
    private void startRain() {
        if (spawner == null) {
            return;
        }
        rainActive = true;
        rainWave = 0;
        rainTime = 0.0;
    }

    // Emit the rain in waves on a fixed cadence. Each wave scatters several pellets at
    // random horizontal positions with random fall speeds (see dropRainWave).
    private void advanceRain(double dtMs) {
        rainTime += dtMs;
        while (rainTime >= RAIN_STEP_MS && rainWave < RAIN_WAVES) {
            rainTime -= RAIN_STEP_MS;
            dropRainWave();
            rainWave++;
        }
        if (rainWave >= RAIN_WAVES) {
            rainActive = false;
        }
    }

    // Drop a single wave of pellets across the width, each falling straight down from
    // the enemy's height. Spawn x and fall speed are randomized per pellet: random x
    // leaves shifting gaps between the pellets (instead of a solid wall), and varied
    // speeds mean the pellets arrive at the bottom at different times, so the player
    // must watch and weave rather than camp in one lane.
    private void dropRainWave() {
        if (spawner == null || frameW <= 0) {
            return;
        }
        // Spawn at the top of the screen (y = 0) so pellets visibly fall down the
        // whole field rather than appearing in mid-air at the boss's height.
        int span = frameW - (RAIN_SIDE_MARGIN * 2);
        if (span < 1) {
            span = 1;
        }
        for (int i = 0; i < RAIN_PER_WAVE; i++) {
            // Random column across the (margin-inset) width.
            double colX = RAIN_SIDE_MARGIN + rng.nextDouble() * span;
            // Random downward speed between the min and max.
            double speed = RAIN_SPEED_MIN
                    + rng.nextDouble() * (RAIN_SPEED_MAX - RAIN_SPEED_MIN);
            // Vertical only, from the top edge: vx = 0, downward positive vy.
            spawner.spawn(new Pellet((int) colX, 0, 0.0, speed, true));
        }
    }

    // Begin a new diagonal-rain attack: two crossed curtains of pellets that sweep from
    // the top edge down at +45 and -45 degrees (screen angles), forming an X the player
    // has to thread.
    private void startDiagonal() {
        if (spawner == null) {
            return;
        }
        diagonalActive = true;
        diagonalWave = 0;
        diagonalTime = 0.0;
    }

    // Emit the diagonal rain in waves on a fixed cadence. Each wave drops one stream of
    // each direction (see dropDiagonalWave).
    private void advanceDiagonal(double dtMs) {
        diagonalTime += dtMs;
        while (diagonalTime >= DIAG_STEP_MS && diagonalWave < DIAG_WAVES) {
            diagonalTime -= DIAG_STEP_MS;
            dropDiagonalWave();
            diagonalWave++;
        }
        if (diagonalWave >= DIAG_WAVES) {
            diagonalActive = false;
        }
    }

    // Drop a single wave of the diagonal attack. Two streams are emitted together: one
    // traveling down-and-to-the-right (+vx, +vy) and one down-and-to-the-left (-vx, +vy),
    // each at 45 degrees so the velocity components are DIAG_SPEED / sqrt(2). Spawn x is
    // randomized across the width and slightly jittered between the two streams so the
    // crossed curtains read as rain rather than two thin solid lines.
    private void dropDiagonalWave() {
        if (spawner == null || frameW <= 0) {
            return;
        }
        // Component of a DIAG_SPEED projectile along each axis at 45 degrees.
        double comp = DIAG_SPEED * 0.7071067811865476; // cos/sin(45deg)
        int span = frameW - (RAIN_SIDE_MARGIN * 2);
        if (span < 1) {
            span = 1;
        }
        for (int i = 0; i < DIAG_PER_WAVE; i++) {
            // Down-right stream (+45 deg from vertical): starts on the left-ish region.
            double colXr = RAIN_SIDE_MARGIN + rng.nextDouble() * span;
            spawner.spawn(new Pellet((int) colXr, 0, comp, comp, true));
            // Down-left stream (-45 deg from vertical): starts on the right-ish region.
            double colXl = RAIN_SIDE_MARGIN + rng.nextDouble() * span;
            spawner.spawn(new Pellet((int) colXl, 0, -comp, comp, true));
        }
    }
}
