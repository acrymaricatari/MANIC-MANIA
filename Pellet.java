import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * Pellet class
 * A small circular sprite whose radius mirrors the player's hitbox
 * (PixelSprite.HITBOX_RADIUS). Pellets can be static collectibles or moving
 * projectiles (when created with a velocity). Projectiles remove themselves
 * once they leave the screen.
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

class Pellet implements Sprite {

    // Shared outline stroke so each of potentially hundreds of live pellets does
    // not allocate a new BasicStroke every frame (a major source of lag).
    private static final BasicStroke OUTLINE = new BasicStroke(2f);

    // Player shot colors: a vivid "battery blue" fill with a darker blue outline.
    private static final Color BATTERY_BLUE = new Color(0, 127, 255);
    private static final Color BATTERY_BLUE_EDGE = new Color(0, 70, 160);
    // Vertical stretch (half-height multiplier) making player shots elongated
    // ellipses that read as fast upward-traveling bolts.
    private static final int PLAYER_SHOT_STRETCH = 3;

    // Center position of the pellet in screen coordinates
    private double x;
    private double y;
    // Velocity in pixels per original game tick
    private final double vx;
    private final double vy;
    // Frame bounds, captured during draw, used to cull off-screen projectiles
    private int frameW = 0;
    private int frameH = 0;
    // Marks a projectile that has left the play area so the game loop can remove it
    private boolean dead = false;
    // True for enemy-fired projectiles that should damage the player on contact
    private final boolean hostile;

    // True if this pellet is one of the player's own shots: a non-hostile moving
    // projectile. These should be removed when they hit an enemy.
    public boolean isPlayerShot() {
        return !hostile && (vx != 0 || vy != 0);
    }

    // True once this pellet has already been "grazed" (passed close to the player
    // without hitting), so the graze bonus is only awarded once per pellet.
    private boolean grazed = false;

    public boolean hasGrazed() {
        return grazed;
    }

    public void markGrazed() {
        grazed = true;
    }
    // True once a projectile has reached an exit edge (bottom or a side wall). The
    // pellet keeps moving (does not stop); this only records the first touch so
    // the game loop can time the 3-second end-of-cycle pause that follows it.
    // (The name predates diagonal rain, which exits through the sides.)
    private boolean reachedBottom = false;

    /*
     * Static pellet constructor (no velocity), e.g. a collectible.
     */
    public Pellet(int x, int y) {
        this(x, y, 0, 0, false);
    }

    /*
     * Moving projectile constructor.
     * vx, vy are in pixels per original (64ms) game tick.
     * hostile true means the pellet damages the player on contact.
     */
    public Pellet(int x, int y, double vx, double vy, boolean hostile) {
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
        this.hostile = hostile;
    }

    @Override
    public void draw(Graphics2D g, double x, double y, int frameW, int frameH) {
        this.x = x;
        this.y = y;
        this.frameW = frameW;
        this.frameH = frameH;

        // Mirror the player hitbox size exactly
        int radius = PixelSprite.HITBOX_RADIUS;
        int px = (int) this.x;
        int py = (int) this.y;

        // Player shots are non-hostile moving projectiles. Render them as vertically
        // elongated, battery-blue ellipses so they read as fast upward-traveling
        // bolts distinct from the round white/red enemy pellets.
        boolean playerShot = !hostile && (vx != 0 || vy != 0);
        if (playerShot) {
            // Few player shots are on screen, so anti-aliasing is affordable here and
            // gives the ellipse a smoother edge.
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);

            int halfH = radius * PLAYER_SHOT_STRETCH;
            g.setColor(BATTERY_BLUE);
            g.fillOval(px - radius, py - halfH, radius * 2, halfH * 2);
            g.setColor(BATTERY_BLUE_EDGE);
            g.setStroke(OUTLINE);
            g.drawOval(px - radius, py - halfH, radius * 2, halfH * 2);
            return;
        }

        // Small pellets render fine without anti-aliasing, which is far cheaper
        // when hundreds are on screen at once during the spiral attack.
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_OFF);

        // White fill with a red outline (inverse of the player hitbox). The outline
        // stroke is shared (OUTLINE) to avoid per-pellet allocations.
        g.setColor(Color.WHITE);
        g.fillOval(px - radius, py - radius, radius * 2, radius * 2);
        g.setColor(Color.RED);
        g.setStroke(OUTLINE);
        g.drawOval(px - radius, py - radius, radius * 2, radius * 2);
    }

    // Advance projectiles each tick; record the first touch of the bottom edge but
    // keep the pellet moving, and cull it once it has left the screen entirely.
    @Override
    public void update(double dt) {
        if (vx == 0 && vy == 0) {
            return;
        }
        this.x += vx * dt;
        this.y += vy * dt;

        int radius = PixelSprite.HITBOX_RADIUS;
        if (frameW > 0 && frameH > 0) {
            // Note the first moment a pellet reaches an exit edge so the game loop can
            // start the end-of-cycle countdown. This covers the bottom edge (normal
            // falling pellets) and the side edges (diagonal-rain pellets, which reach a
            // wall before the bottom on a tall screen). The pellet does not stop.
            if (vy > 0 && this.y + radius >= frameH) {
                this.reachedBottom = true;
            }
            if (vx > 0 && this.x + radius >= frameW) {
                this.reachedBottom = true;
            } else if (vx < 0 && this.x - radius <= 0) {
                this.reachedBottom = true;
            }
            if (this.x < -radius || this.x > frameW + radius
                    || this.y < -radius || this.y > frameH + radius) {
                this.dead = true;
            }
        }
    }

    @Override
    public double getX() {
        return this.x;
    }

    @Override
    public double getY() {
        return this.y;
    }

    // Position is driven by velocity, so external move deltas are ignored.
    @Override
    public void move(double dx, double dy) {
    }

    // True if this is a projectile that has left the play area.
    @Override
    public boolean isDead() {
        return this.dead;
    }

    // Mark this pellet dead so the game loop removes it (e.g. after a hit).
    public void markDead() {
        this.dead = true;
    }

    // True if this pellet damages the player on contact (enemy-fired).
    public boolean isHostile() {
        return this.hostile;
    }

    // Radius used for collision, mirroring the player hitbox size.
    public static int getRadius() {
        return PixelSprite.HITBOX_RADIUS;
    }

    // True if this projectile has touched the bottom edge (it keeps moving past it).
    public boolean hasReachedBottom() {
        return this.reachedBottom;
    }
}
