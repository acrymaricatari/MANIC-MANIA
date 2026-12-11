import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JUnit 5 tests for MANIC MANIA.
 *
 * Test priorities follow the decomposition table in DECISIONS.md: only steps whose
 * oracle is "test / run" (or "test") are covered here, in table order:
 *
 *   Step 3  - Collisions (walls block)
 *   Step 6  - Collisions (player's bullets hit enemy)
 *   Step 7  - Collisions (enemy's bullets hit player)
 *   Step 8  - Score, enemy health, lives counter
 *   Step 9  - Enemy movement + lose condition
 *   Step 17 - Damage increases when closer to the enemy
 *   Step 19 - Twist: damage multiplier powerup
 *   Step 20 - Twist: shotgun-firing mode powerup
 *   Step 21 - Twist: obstacle clearing (cleanse) powerup
 *
 * Several behaviors under test are private inside GamePanel (e.g.
 * checkCollisions, proximityDamage, checkPowerupPickup), so the tests reach
 * into them via reflection. The game classes themselves are unmodified.
 *
 * To run from the project root:
 *   rm -rf build-test && javac -cp .:junit-console.jar -d build-test *.java
 *   java -Djava.awt.headless=true -cp build-test:junit-console.jar \
 *        org.junit.platform.console.ConsoleLauncher \
 *        --select-class GameTests --disable-ansi-colors
 *
 * NOTE: keep '.' OFF the runtime classpath, otherwise stale top-level *.class
 * files (left over from earlier builds) shadow the fresh classes in build-test/.
 */
public class GameTests {

    // ------------------------------------------------------------------
    // Test doubles
    // ------------------------------------------------------------------

    /**
     * Controllable player stand-in. getCenterX/getCenterY return (cx, cy), which
     * is where GamePanel's collision and pickup code measures from. move() records
     * the last delta so tests can assert how far the player was asked to travel.
     */
    private static class TestSprite implements Sprite {
        final int hw, hh;
        double cx, cy;
        boolean dead = false;
        double lastDx = Double.NaN, lastDy = Double.NaN;

        TestSprite(int hw, int hh, double cx, double cy) {
            this.hw = hw; this.hh = hh; this.cx = cx; this.cy = cy;
        }
        @Override public void draw(Graphics2D g, double x, double y, int fw, int fh) { }
        @Override public double getX() { return cx - hw / 2.0; }
        @Override public double getY() { return cy - hh / 2.0; }
        @Override public void move(double dx, double dy) { lastDx = dx; lastDy = dy; }
        @Override public double getCenterX() { return cx; }
        @Override public double getCenterY() { return cy; }
        @Override public boolean isDead() { return dead; }
    }

    // ------------------------------------------------------------------
    // Shared GamePanel instance (built once for the whole class)
    // ------------------------------------------------------------------

    private static final Object PANEL = makePanel();

    private static Object makePanel() {
        try {
            Class<?> c = Class.forName("GamePanel");
            Constructor<?> ctor = c.getDeclaredConstructor(Color.class);
            ctor.setAccessible(true);
            return ctor.newInstance(Color.BLACK);
        } catch (Exception e) {
            throw new RuntimeException("Could not construct GamePanel", e);
        }
    }

    // ------------------------------------------------------------------
    // Reflection helpers
    // ------------------------------------------------------------------

    /** Find a field on the class itself or any superclass (inherited fields live
     * on the parent, and getDeclaredField does not see those). */
    private static Field field(Class<?> c, String name) throws Exception {
        Class<?> cc = c;
        while (cc != null && cc != Object.class) {
            try {
                Field f = cc.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                cc = cc.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name + " (not found on " + c + " or any superclass)");
    }

    private static void setField(Object target, String name, Object value) {
        try {
            field(target.getClass(), name).set(target, value);
        } catch (Exception e) {
            throw new RuntimeException("setField " + name, e);
        }
    }

    private static Object getField(Object target, String name) {
        try {
            return field(target.getClass(), name).get(target);
        } catch (Exception e) {
            throw new RuntimeException("getField " + name, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T getPanelField(String name) {
        return (T) getField(PANEL, name);
    }

    private static void setPanelField(String name, Object value) {
        setField(PANEL, name, value);
    }

    private static void callPanelMethod(String name, Class<?>[] sig, Object... args) {
        try {
            Method m = methodOnHierarchy(PANEL.getClass(), name, sig);
            m.setAccessible(true);
            m.invoke(PANEL, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new RuntimeException(cause);
        } catch (Exception e) {
            throw new RuntimeException("method " + name, e);
        }
    }

    /** Find a method on the class itself or any superclass. */
    private static Method methodOnHierarchy(Class<?> c, String name, Class<?>[] sig)
            throws NoSuchMethodException {
        Class<?> cc = c;
        while (cc != null && cc != Object.class) {
            try {
                return cc.getDeclaredMethod(name, sig);
            } catch (NoSuchMethodException e) {
                cc = cc.getSuperclass();
            }
        }
        throw new NoSuchMethodException(name);
    }

    private static void setPlayer(Sprite p) {
        setPanelField("player", p);
    }

    // ------------------------------------------------------------------
    // Constants read from the classes under test
    // ------------------------------------------------------------------

    private static int hitboxRadius() {
        try {
            return field(PixelSprite.class, "HITBOX_RADIUS").getInt(null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ------------------------------------------------------------------
    // STEP 3: Collisions (walls block)
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 3 - wall collisions")
    void wallCollisions(@TempDir Path dir) {
        PixelSprite s = makeClampedSprite(dir, 40, 40, 200, 300);
        s.move(-5000, 0);
        assertEquals(0.0, s.getX(), 1e-9, "player cannot move left of the left wall");
        s.move(5000, 0);
        // displayW = (frameW / 8) * scale = 25, so the right clamp is frameW - 25.
        assertEquals(200.0 - 25.0, s.getX(), 1e-9, "player cannot move past the right wall");
        s.move(0, 5000);
        // displayH = displayW = 25, so the bottom clamp is frameH - 25.
        assertEquals(300.0 - 25.0, s.getY(), 1e-9, "player cannot move below the bottom wall");
    }

    @Test
    @DisplayName("Step 3 - no frame size means no clamping")
    void noClampWithoutFrame() {
        // A nonexistent file makes ImageIO.read return null (no exception), so the
        // sprite is constructed with frameW/frameH/displayW all still 0: no clamping.
        PixelSprite s = new PixelSprite("no-such-sprite-xyz.png", 100, 100);
        s.move(-1000, -1000);
        assertTrue(s.getX() < 0, "no frame size -> no clamping (x free)");
    }

    @Test
    @DisplayName("Step 3 - player movement steps by SPEED per tick")
    void movementSpeed() {
        TestSprite p = new TestSprite(hitboxRadius(), hitboxRadius(), 220, 300);
        setPlayer(p);
        setPanelField("keysDown", new java.util.HashSet<>(
                java.util.List.of(java.awt.event.KeyEvent.VK_LEFT)));
        callPanelMethod("updatePlayer", new Class<?>[]{double.class}, 1.0);
        assertEquals(-PixelSprite.getSpeed(), p.lastDx, 1e-9,
                "holding LEFT moves the player left by SPEED");
        assertEquals(0.0, p.lastDy, 1e-9);
    }

    // ------------------------------------------------------------------
    // STEP 6: Player bullets hit enemy
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 6 - a player shot overlapping the enemy deals damage and scores")
    void playerShotHitsEnemy() {
        Enemy en = makeEnemyAt("Boss", 100, 200, 260);
        setSpriteFrame(en, 440, 680, 1);

        Pellet shot = new Pellet(220, 260, 0, -24, false);
        List<Object> sprites = new ArrayList<>();
        sprites.add(shot);
        sprites.add(en);
        setPanelField("sprites", sprites);
        setPanelField("score", 0);
        setPanelField("damageMultiplier", 1.0);

        callPanelMethod("checkPlayerShotHits", new Class<?>[]{});

        assertTrue(shot.isDead(), "the shot is consumed on impact");
        assertTrue(en.getHealth() < 100, "the shot dealt proximity damage");
        assertEquals(10, (Integer) getPanelField("score"), "a hit awards HIT_SCORE (10)");
    }

    @Test
    @DisplayName("Step 6 - a player shot far from the enemy does nothing")
    void playerShotMissesEnemy() {
        Enemy en = makeEnemyAt("Boss", 100, 200, 100);
        setSpriteFrame(en, 440, 680, 1);
        Pellet shot = new Pellet(30, 300, 0, -24, false);
        List<Object> sprites = new ArrayList<>();
        sprites.add(shot);
        sprites.add(en);
        setPanelField("sprites", sprites);
        setPanelField("score", 0);

        callPanelMethod("checkPlayerShotHits", new Class<?>[]{});

        assertFalse(shot.isDead(), "a shot that misses is not consumed");
        assertEquals(100, en.getHealth(), "no damage dealt");
        assertEquals(0, (Integer) getPanelField("score"), "no score awarded");
    }

    // ------------------------------------------------------------------
    // STEP 7: Enemy bullets hit player
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 7 - a hostile pellet touching the player costs a life")
    void hostilePelletHitsPlayer() {
        TestSprite p = new TestSprite(hitboxRadius(), hitboxRadius(), 220, 300);
        setPlayer(p);
        Pellet hostile = new Pellet(220, 300, 0, 7, true);
        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(hostile);
        setPanelField("sprites", sprites);
        setPanelField("lives", 3);
        setPanelField("invulnTimerMs", 0);

        callPanelMethod("checkCollisions", new Class<?>[]{});

        assertEquals(2, (Integer) getPanelField("lives"), "one life lost on contact");
        assertTrue(hostile.isDead(), "the pellet is consumed on impact");
        assertTrue((Integer) getPanelField("invulnTimerMs") > 0,
                "the player becomes briefly invulnerable after a hit");
    }

    @Test
    @DisplayName("Step 7 - pellets cannot drain lives while invulnerable")
    void invulnerabilityPreventsHits() {
        TestSprite p = new TestSprite(hitboxRadius(), hitboxRadius(), 220, 300);
        setPlayer(p);
        Pellet hostile = new Pellet(220, 300, 0, 7, true);
        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(hostile);
        setPanelField("sprites", sprites);
        setPanelField("lives", 3);
        setPanelField("invulnTimerMs", 1000);

        callPanelMethod("checkCollisions", new Class<?>[]{});

        assertEquals(3, (Integer) getPanelField("lives"), "no life lost while invulnerable");
        assertFalse(hostile.isDead(), "the pellet is not consumed while invulnerable");
    }

    @Test
    @DisplayName("Step 7 - losing the last life triggers game over")
    void lastLifeLossTriggersGameOver() {
        TestSprite p = new TestSprite(hitboxRadius(), hitboxRadius(), 220, 300);
        setPlayer(p);
        Pellet hostile = new Pellet(220, 300, 0, 7, true);
        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(hostile);
        setPanelField("sprites", sprites);
        setPanelField("lives", 1);
        setPanelField("invulnTimerMs", 0);
        setPanelField("gameOver", false);

        callPanelMethod("checkCollisions", new Class<?>[]{});

        assertEquals(0, (Integer) getPanelField("lives"));
        assertTrue((Boolean) getPanelField("gameOver"), "game over when lives reach zero");
    }

    @Test
    @DisplayName("Step 8 - a graze scores a point, once")
    void grazeScoresOnce() {
        int r = hitboxRadius();
        TestSprite p = new TestSprite(r, r, 220, 300);
        setPlayer(p);
        // combined = r + r = 12; graze margin = 14 -> graze distance = 26.
        Pellet hostile = new Pellet(220 + 20, 300, 0, 7, true); // 20 px away
        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(hostile);
        setPanelField("sprites", sprites);
        setPanelField("lives", 3);
        setPanelField("invulnTimerMs", 0);
        setPanelField("score", 0);

        callPanelMethod("checkCollisions", new Class<?>[]{});
        int afterFirst = getPanelField("score");
        assertEquals(1, afterFirst, "a graze awards GRAZE_SCORE");
        assertFalse(hostile.isDead(), "a graze does not consume the pellet");
        assertEquals(3, (Integer) getPanelField("lives"), "a graze does not cost a life");

        callPanelMethod("checkCollisions", new Class<?>[]{});
        assertEquals(afterFirst, (Integer) getPanelField("score"), "the same pellet grazes at most once");
    }

    // ------------------------------------------------------------------
    // STEP 8: Score / enemy health / lives counter
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 8 - enemy health clamps at zero and reads the fraction")
    void enemyHealthClamps() {
        Enemy e = makeEnemy("Emerald Queen", 100);
        e.takeDamage(30);
        assertEquals(70, e.getHealth());
        assertEquals(0.7, e.getHealthFraction(), 1e-9);
        e.takeDamage(9999);
        assertEquals(0, e.getHealth(), "health never goes negative");
        assertTrue(e.isDead(), "the enemy is dead at zero health");
    }

    @Test
    @DisplayName("Step 8 - buildWorld resets the run (score, lives, damage boost)")
    void buildWorldResetsRun() {
        setPanelField("lives", 5);
        setPanelField("score", 999);
        setPanelField("damageMultiplier", 2.25);
        try {
            PANEL.getClass().getMethod("buildWorld").invoke(PANEL);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertEquals(3, (Integer) getPanelField("lives"), "a fresh run restores 3 lives");
        assertEquals(0, (Integer) getPanelField("score"), "a fresh run restores 0 score");
        assertEquals(1.0, (double) getPanelField("damageMultiplier"), 1e-9,
                "a fresh run clears the damage boost");
    }

    // ------------------------------------------------------------------
    // STEP 9: Enemy movement + lose condition
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 9 - the enemy bounces off the side walls while moving")
    void enemyBouncesOffWalls() {
        Enemy e = makeEnemy("Spiral Maiden", 100);
        setSpriteFrame(e, 440, 680, 1);
        moveEnemyTo(e, 440 - 40, 60);
        double xBefore = e.getX();
        e.update(1.0);
        assertTrue(e.getX() < xBefore, "enemy turned left after hitting the right margin");

        moveEnemyTo(e, 0, 60);
        e.update(1.0);
        assertTrue(e.getX() > 0, "enemy turned right after hitting the left margin");

        moveEnemyTo(e, 200, 680);
        e.update(1.0);
        assertTrue(e.getY() < 680 * 0.11 + 1.0, "enemy is pulled back into the top band");
    }

    @Test
    @DisplayName("Step 9 - the enemy resumes attacking after a pause")
    void enemyPauseCycleResumes() {
        Enemy e = makeEnemy("Spiral Maiden", 100);
        setSpriteFrame(e, 440, 680, 1);
        moveEnemyTo(e, 200, 60);

        e.update(1.0);
        assertFalse(isPausing(e), "the boss is attacking right away");

        e.beginPause();
        assertTrue(isPausing(e), "beginPause flips the boss into its pause phase");

        for (int i = 0; i < 12; i++) {
            e.update(1.0);
        }
        assertFalse(isPausing(e), "after PAUSE_MS the boss resumes attacking");
    }

    // ------------------------------------------------------------------
    // STEP 17: Proximity damage
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 17 - damage scales up as the player approaches the enemy")
    void proximityDamageScales() {
        TestSprite p = new TestSprite(6, 6, 220, 300);
        setPlayer(p);
        Enemy near = makeEnemyAt("Boss", 100, 220, 260);
        Enemy far = makeEnemyAt("Boss", 100, 220, -300);

        int dmgNear = callProximityDamage(near);
        int dmgFar = callProximityDamage(far);

        assertEquals(Enemy.HIT_DAMAGE, dmgNear, "close range deals the maximum");
        assertTrue(dmgFar <= 1, "long range deals the minimum (1)");
        assertTrue(dmgNear > dmgFar, "nearer means more damage per hit");
    }

    @Test
    @DisplayName("Step 17 - proximity damage is multiplied by the active powerup boost")
    void proximityDamageScalesWithMultiplier() {
        TestSprite p = new TestSprite(6, 6, 220, 300);
        setPlayer(p);
        Enemy near = makeEnemyAt("Boss", 100, 220, 260);

        setPanelField("damageMultiplier", 1.0);
        int base = callProximityDamage(near);
        setPanelField("damageMultiplier", PowerUp.DAMAGE_MULTIPLIER);
        int boosted = callProximityDamage(near);

        assertEquals((int) Math.round(base * PowerUp.DAMAGE_MULTIPLIER), boosted,
                "a 1.5x powerup multiplies proximity damage");
    }

    // ------------------------------------------------------------------
    // STEP 19: Twist - damage multiplier powerup
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 19 - picking up a DAMAGE powerup raises the multiplier and arms a timer")
    void damagePowerupPickup() {
        TestSprite p = new TestSprite(6, 6, 220, 300);
        setPlayer(p);
        PowerUp pu = new PowerUp(220, 300, 0, PowerUp.SPEED, PowerUp.Kind.DAMAGE);
        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(pu);
        setPanelField("sprites", sprites);
        setPanelField("player", p);
        setPanelField("damageMultiplier", 1.0);
        setPanelField("powerupTimerMs", 0.0);

        callPanelMethod("checkPowerupPickup", new Class<?>[]{});

        assertEquals(PowerUp.DAMAGE_MULTIPLIER,
                (double) getPanelField("damageMultiplier"), 1e-9,
                "the multiplier is now 1.5x");
        assertTrue((Double) getPanelField("powerupTimerMs") > 0, "the boost timer is running");
        assertTrue(pu.isDead(), "the collected powerup is removed");
    }

    @Test
    @DisplayName("Step 19 - the damage boost expires back to 1.0 after its duration")
    void damagePowerupExpires() {
        setPanelField("damageMultiplier", PowerUp.DAMAGE_MULTIPLIER);
        setPanelField("powerupTimerMs", 100.0);
        runOneTick(200.0);
        assertEquals(1.0, (double) getPanelField("damageMultiplier"), 1e-9,
                "after the timer runs out the multiplier returns to 1.0");
        assertEquals(0.0, (double) getPanelField("powerupTimerMs"), 1e-9);
    }

    @Test
    @DisplayName("Step 19 - the boost is still active partway through its duration")
    void damagePowerupPersists() {
        setPanelField("damageMultiplier", PowerUp.DAMAGE_MULTIPLIER);
        setPanelField("powerupTimerMs", 9000.0);
        runOneTick(100.0);
        assertEquals(PowerUp.DAMAGE_MULTIPLIER,
                (double) getPanelField("damageMultiplier"), 1e-9,
                "the multiplier is unchanged while the timer is still running");
        // The tick subtracts dtMs = (now - lastFrameNs) / 1e6; the EDT timer
        // may sneak in between our rewind and the manual invocation, so the
        // actual decrement can be slightly less than 100.0. Accept any value in
        // (8800, 8950] — the point is that the timer is counting down, not the
        // exact arithmetic.
        double after = (double) getPanelField("powerupTimerMs");
        assertTrue(after > 8800.0 && after <= 8950.0,
                "timer counts down (expected ~8900, got " + after + ")");
    }

    // ------------------------------------------------------------------
    // STEP 20: Twist - shotgun powerup
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 20 - picking up a SHOTGUN powerup activates shotgun mode")
    void shotgunPowerupPickup() {
        TestSprite p = new TestSprite(6, 6, 220, 300);
        setPlayer(p);
        PowerUp pu = new PowerUp(220, 300, 0, PowerUp.SPEED, PowerUp.Kind.SHOTGUN);
        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(pu);
        setPanelField("sprites", sprites);
        setPanelField("player", p);
        setPanelField("shotgunActive", false);
        setPanelField("shotgunTimerMs", 0.0);

        callPanelMethod("checkPowerupPickup", new Class<?>[]{});

        assertTrue((Boolean) getPanelField("shotgunActive"), "shotgun mode is active");
        assertTrue((Double) getPanelField("shotgunTimerMs") > 0, "shotgun timer is running");
        assertTrue(pu.isDead(), "the collected powerup is removed");
    }

    @Test
    @DisplayName("Step 20 - shotgun mode fires 4 pellets; without it, 2")
    void shotgunAddsDiagonalBarrels() throws Exception {
        TestSprite p = new TestSprite(6, 6, 220, 300);
        setPlayer(p);
        setPanelField("sprites", new ArrayList<>());
        setPanelField("playerFireTimerMs", 0.0);

        Method fire = PANEL.getClass().getDeclaredMethod("firePlayerWeapon", double.class);
        fire.setAccessible(true);

        // Normal mode: two straight-up barrels (vx == 0).
        setPanelField("shotgunActive", false);
        @SuppressWarnings("unchecked")
        List<Sprite> pending0 = (List<Sprite>) getPanelField("pendingAdd");
        pending0.clear(); // shared panel: drop anything a prior test queued
        fire.invoke(PANEL, 400.0);
        @SuppressWarnings("unchecked")
        List<Sprite> pending = (List<Sprite>) getPanelField("pendingAdd");
        assertEquals(2, pending.size(), "normal mode fires two straight-up barrels");
        for (Sprite s : pending) {
            Pellet pel = (Pellet) s;
            assertTrue(pel.isPlayerShot(), "normal-mode barrels are player shots");
            assertEquals(0.0, pelletVx(pel), 1e-9, "normal barrels travel straight up (vx == 0)");
        }

        // Shotgun mode: two extra diagonal barrels (vx != 0).
        pending.clear();
        setPanelField("shotgunActive", true);
        fire.invoke(PANEL, 400.0);
        assertEquals(4, pending.size(), "shotgun mode fires two extra diagonal barrels");
        int diagonal = 0;
        for (Sprite s : pending) {
            Pellet pel = (Pellet) s;
            if (pelletVx(pel) != 0.0) {
                diagonal++;
            }
        }
        assertEquals(2, diagonal, "exactly two of the four barrels are diagonal");
    }

    @Test
    @DisplayName("Step 20 - shotgun mode expires after its duration")
    void shotgunModeExpires() {
        setPanelField("shotgunActive", true);
        setPanelField("shotgunTimerMs", 100.0);
        runOneTick(200.0);
        assertFalse((Boolean) getPanelField("shotgunActive"), "shotgun mode has expired");
        assertEquals(0.0, (double) getPanelField("shotgunTimerMs"), 1e-9);
    }

    // ------------------------------------------------------------------
    // STEP 21: Twist - cleanse powerup
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Step 21 - a CLEANSE pickup clears nearby hostile pellets but keeps far ones")
    void cleansePowerupClearsNearbyPellets() {
        TestSprite p = new TestSprite(6, 6, 220, 300);
        setPlayer(p);

        Pellet near = new Pellet(240, 320, 0, 7, true);
        Pellet far = new Pellet(20, 50, 0, 7, true);
        Pellet playerShot = new Pellet(225, 280, 0, -24, false);
        PowerUp pu = new PowerUp(220, 300, 0, PowerUp.SPEED, PowerUp.Kind.CLEANSE);

        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(near);
        sprites.add(far);
        sprites.add(playerShot);
        sprites.add(pu);
        setPanelField("sprites", sprites);
        setPanelField("player", p);

        callPanelMethod("checkPowerupPickup", new Class<?>[]{});

        assertTrue(near.isDead(), "a hostile pellet inside the cleanse radius is removed");
        assertFalse(far.isDead(), "a hostile pellet outside the radius is kept");
        assertFalse(playerShot.isDead(), "the player's own shots are never cleansed");
        assertTrue(pu.isDead(), "the collected powerup is removed");
    }

    @Test
    @DisplayName("Step 21 - cleanse radius is generous (clears pellets up to 240px away)")
    void cleanseRadiusBoundary() {
        double radius = readCleanseRadius();
        assertEquals(240.0, radius, 1e-9, "CLEANSE_RADIUS is 240 px");

        TestSprite p = new TestSprite(6, 6, 220, 300);
        setPlayer(p);
        Pellet edge = new Pellet(220 + (int) radius, 300, 0, 7, true);
        Pellet beyond = new Pellet(220 + (int) radius + 5, 300, 0, 7, true);
        PowerUp pu = new PowerUp(220, 300, 0, PowerUp.SPEED, PowerUp.Kind.CLEANSE);

        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(edge);
        sprites.add(beyond);
        sprites.add(pu);
        setPanelField("sprites", sprites);
        setPanelField("player", p);

        callPanelMethod("checkPowerupPickup", new Class<?>[]{});

        assertTrue(edge.isDead(), "a pellet right at the radius edge is cleared");
        assertFalse(beyond.isDead(), "a pellet just past the radius is kept");
    }

    @Test
    @DisplayName("Step 21 - CLEANSE does not alter the damage or shotgun state")
    void cleanseDoesNotAffectOtherModes() {
        TestSprite p = new TestSprite(6, 6, 220, 300);
        setPlayer(p);
        PowerUp pu = new PowerUp(220, 300, 0, PowerUp.SPEED, PowerUp.Kind.CLEANSE);
        List<Object> sprites = new ArrayList<>();
        sprites.add(p);
        sprites.add(pu);
        setPanelField("sprites", sprites);
        setPanelField("player", p);
        setPanelField("damageMultiplier", 1.0);
        setPanelField("shotgunActive", false);

        callPanelMethod("checkPowerupPickup", new Class<?>[]{});

        assertEquals(1.0, (double) getPanelField("damageMultiplier"), 1e-9,
                "CLEANSE does not grant a damage boost");
        assertFalse((Boolean) getPanelField("shotgunActive"),
                "CLEANSE does not grant shotgun mode");
    }

    // ------------------------------------------------------------------
    // Helpers for driving the game loop deterministically
    // ------------------------------------------------------------------

    /**
     * Run exactly one game tick of dtMs milliseconds by firing the timer's action
     * with a synthetic event. lastFrameNs is rewound so dt matches dtMs exactly.
     */
    /**
     * Runs exactly one tick of the panel's game loop on the calling thread with
     * a deterministic elapsed time.
     *
     * The Swing Timer's own hook (fireActionPerformed) is protected by the
     * java.desktop module, and its internal state would add a second,
     * non-deterministic delta, so instead we grab the registered action
     * listener via the public Timer.getListeners(Class) API and invoke it
     * directly.
     *
     * @param dtMs the exact number of milliseconds the tick should advance by
     */
    private static void runOneTick(double dtMs) {
        try {
            // The tick lambda no-ops while the panel is on the title / game-over /
            // level-complete / victory screens, so force the run state to be active.
            setPanelField("title", false);
            setPanelField("gameOver", false);
            setPanelField("levelComplete", false);
            setPanelField("victory", false);
            javax.swing.Timer timer = getPanelField("gameTimer");
            // The panel registers its tick lambda as the (only) action listener
            // on gameTimer; fetch it through the public EventListenerList API.
            List<java.awt.event.ActionListener> l = java.util.Arrays.asList(
                    timer.getListeners(java.awt.event.ActionListener.class));
            assertTrue(!l.isEmpty(), "the game timer has an action listener");
            // Rewind the last-frame timestamp so the tick's own
            // (now - lastFrameNs) computation yields exactly dtMs.
            Field lastNs = field(PANEL.getClass(), "lastFrameNs");
            lastNs.setLong(PANEL, System.nanoTime() - (long) (dtMs * 1_000_000L));
            java.awt.event.ActionEvent ev = new java.awt.event.ActionEvent(
                    timer, java.awt.event.ActionEvent.ACTION_PERFORMED, "tick");
            l.get(0).actionPerformed(ev);
        } catch (Exception e) {
            throw new RuntimeException("runOneTick failed", e);
        }
    }

    private static double readCleanseRadius() {
        try {
            return field(PANEL.getClass(), "CLEANSE_RADIUS").getDouble(null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ------------------------------------------------------------------
    // Enemy / sprite factories
    // ------------------------------------------------------------------

    private static Enemy makeEnemy(String name, int maxHealth) {
        try {
            Class<?> c = Class.forName("Enemy");
            Constructor<?> ctor = c.getDeclaredConstructor(String.class, int.class,
                    int.class, int.class, Sprite.class, SpriteSpawner.class, String.class,
                    int.class, boolean.class, double.class, boolean.class);
            ctor.setAccessible(true);
            return (Enemy) ctor.newInstance("sprites/spiralmaidenIDLE.png", 200, 60, 1,
                    new TestSprite(6, 6, 220, 300),
                    (SpriteSpawner) s -> { }, name, maxHealth, false, 1.0, false);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Enemy makeEnemyAt(String name, int maxHealth, int x, int y) {
        Enemy e = makeEnemy(name, maxHealth);
        moveEnemyTo(e, x, y);
        return e;
    }

    private static void moveEnemyTo(Enemy e, int x, int y) {
        setField(e, "x", (double) x);
        setField(e, "y", (double) y);
    }

    private static boolean isPausing(Enemy e) {
        return (Boolean) getField(e, "pausing");
    }

    private static int callProximityDamage(Enemy en) {
        try {
            Method m = PANEL.getClass().getDeclaredMethod("proximityDamage", Enemy.class);
            m.setAccessible(true);
            return (Integer) m.invoke(PANEL, en);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static double pelletVx(Pellet p) {
        try {
            return field(Pellet.class, "vx").getDouble(p);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** Give a sprite the frame bounds it uses to know the screen size. */
    private static void setSpriteFrame(Sprite s, int w, int h, int scale) {
        int disp = (w / 8) * scale;
        setField(s, "frameW", w);
        setField(s, "frameH", h);
        setField(s, "displayW", disp);
        setField(s, "displayH", disp);
    }

    /** Build a clamped PixelSprite that knows its frame size, for wall tests. */
    private static PixelSprite makeClampedSprite(Path dir, int w, int h, int frameW, int frameH) {
        try {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            File f = dir.resolve("test-sprite.png").toFile();
            javax.imageio.ImageIO.write(img, "png", f);
            PixelSprite s = new PixelSprite(f.getAbsolutePath(), 100, 100, true, 1);
            setSpriteFrame(s, frameW, frameH, 1);
            return s;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
