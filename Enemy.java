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

    // Used for picking the spiral's starting angle.
    private final Random rng = new Random();

    // Alternates attack patterns cycle-to-cycle: true fires the fan, false the spiral.
    private boolean nextAttackIsFan = true;

    // Health system. The enemy starts at full health; each player shot that hits
    // removes HIT_DAMAGE. The health bar (drawn by GamePanel) reflects the current
    // fraction, and the enemy is removed from the game once health reaches zero.
    public static final int MAX_HEALTH = 100;
    public static final int HIT_DAMAGE = 5;
    private int health = MAX_HEALTH;

    // Display name shown in the HUD (top-left) as the boss health-bar label.
    public static final String NAME = "Spiral Maiden";

    public String getName() {
        return NAME;
    }

    public Enemy(String filename, int x, int y, int scale, Sprite player,
            SpriteSpawner spawner) {
        super(filename, x, y, false, scale);
        // Slow movement: a few pixels per tick, more horizontal than vertical.
        this.vx = 1.5;
        this.vy = 0.6;
        this.player = player;
        this.spawner = spawner;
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

    public static int getMaxHealth() {
        return MAX_HEALTH;
    }

    public double getHealthFraction() {
        return (double) health / (double) MAX_HEALTH;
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

    // Alternate between the two attack patterns, cycle to cycle.
    private void chooseAttack() {
        if (nextAttackIsFan) {
            startFan();
        } else {
            startSpiral();
        }
        nextAttackIsFan = !nextAttackIsFan;
    }

    // Begin a new fan attack. The fan fires FAN_SHOTS volleys over time in
    // advanceFan(), each re-aimed at the player's current position.
    private void startFan() {
        fanActive = true;
        fanShot = 0;
        fanTime = FAN_SHOT_INTERVAL_MS; // fire the first volley immediately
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
                    ? FAN_SHOT_INTERVAL_MS + FAN_CYCLE_PAUSE_MS
                    : FAN_SHOT_INTERVAL_MS;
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

        for (int i = 0; i < FAN_PELLET_COUNT; i++) {
            // Evenly distribute across the fan, centered on baseAngle.
            double t = (FAN_PELLET_COUNT == 1) ? 0.0
                    : (2.0 * i / (FAN_PELLET_COUNT - 1)) - 1.0; // -1 .. 1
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
        double armSpacing = 2.0 * Math.PI / SPIRAL_ARMS;
        while (spiralTime >= SPIRAL_STEP_MS && spiralStep < SPIRAL_PELLETS) {
            spiralTime -= SPIRAL_STEP_MS;
            double ex = getCenterX();
            double ey = getCenterY();
            double baseAngle = spiralBaseAngle + spiralStep * SPIRAL_STEP_ROTATION;
            // Alternate full/intermediate rings to interleave and close the gaps.
            double intermediate = (spiralStep % 2 == 1) ? armSpacing / 2.0 : 0.0;
            for (int a = 0; a < SPIRAL_ARMS; a++) {
                double angle = baseAngle + intermediate + a * armSpacing;
                double pvx = Math.cos(angle) * PELLET_SPEED;
                double pvy = Math.sin(angle) * PELLET_SPEED;
                spawner.spawn(new Pellet((int) ex, (int) ey, pvx, pvy, true));
            }
            spiralStep++;
        }
        if (spiralStep >= SPIRAL_PELLETS) {
            spiralActive = false;
        }
    }
}
