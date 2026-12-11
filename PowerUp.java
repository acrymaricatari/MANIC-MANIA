import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/**
 * PowerUp class
 * A moving, collectible pickup that the boss emits along with its attack, so it
 * travels down the screen in the same stream as the pellets rather than sitting
 * statically in the arena. There are two kinds:
 *
 *   DAMAGE  (gold diamond, "1.5x") - raises the player's per-hit damage by 1.5x
 *                                    for a fixed duration.
 *   SHOTGUN (blue diamond, "SG")   - adds a "shotgun" firing mode that shoots two
 *                                    extra pellets diagonally upward for a fixed
 *                                    duration.
 *   CLEANSE (green diamond, "CLR") - instantly clears all enemy pellets within a
 *                                    radius of the player.
 *
 * The pickup is culled once it leaves the play area (it does not damage the player
 * on contact).
 *
 * @author Colin Sirait
 * @version December 11, 2026
 */

class PowerUp implements Sprite {

    // The two powerup types the boss can drop.
    public enum Kind {
        DAMAGE, SHOTGUN, CLEANSE
    }

    // Pickup radius for collision (a bit larger than the visual for easy grabs).
    static final int RADIUS = 18;

    // The damage multiplier the DAMAGE pickup grants on collection.
    public static final double DAMAGE_MULTIPLIER = 1.5;

    // Fall speed, in pixels per original (64ms) game tick. Slower than the enemy
    // pellets (7.0) so the drifting pickup is easier to chase and grab.
    public static final double SPEED = 5.0;

    // Center position of the pickup in screen coordinates.
    private double x;
    private double y;
    // Velocity in pixels per original game tick (drives its motion like a pellet).
    private final double vx;
    private final double vy;
    // Which powerup this is.
    private final Kind kind;
    // Frame bounds, captured during draw, used to cull the pickup off-screen.
    private int frameW = 0;
    private int frameH = 0;
    private boolean dead = false;

    /*
     * Create a moving powerup at the given center position.
     * vx, vy are in pixels per original (64ms) game tick, matching Pellet.
     */
    public PowerUp(double x, double y, double vx, double vy, Kind kind) {
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
        this.kind = kind;
    }

    // The kind of powerup this is.
    public Kind getKind() {
        return kind;
    }

    @Override
    public void draw(Graphics2D g, double xx, double yy, int frameW, int frameH) {
        this.x = xx;
        this.y = yy;
        this.frameW = frameW;
        this.frameH = frameH;

        int r = RADIUS;
        int px = (int) this.x;
        int py = (int) this.y;

        // DAMAGE = gold (matches its "1.5x" boost), SHOTGUN = battery blue (matches
        // the player-shot color the shotgun mode adds).
        Color body, edge;
        String label;
        switch (kind) {
            case SHOTGUN:
                body = new Color(0, 127, 255);
                edge = new Color(0, 70, 160);
                label = "SG";
                break;
            case CLEANSE:
                body = new Color(80, 220, 120);
                edge = new Color(30, 130, 60);
                label = "CLR";
                break;
            case DAMAGE:
            default:
                body = new Color(255, 200, 0);
                edge = new Color(150, 110, 0);
                label = DAMAGE_MULTIPLIER + "x";
                break;
        }
        Color text = new Color(255, 255, 255);

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_ON);

        // Diamond (rotated square) body: darker edge, then a smaller colored fill.
        int[] xs = {px, px + r, px, px - r};
        int[] ys = {py - r, py, py + r, py};
        g2.setColor(edge);
        g2.fillPolygon(xs, ys, 4);

        int r2 = r - 3;
        int[] xs2 = {px, px + r2, px, px - r2};
        int[] ys2 = {py - r2, py, py + r2, py};
        g2.setColor(body);
        g2.fillPolygon(xs2, ys2, 4);

        // Label centered on the diamond.
        g2.setFont(new Font("SansSerif", Font.BOLD, 14));
        FontMetrics fm = g2.getFontMetrics();
        int tw = fm.stringWidth(label);
        int th = fm.getAscent();
        g2.setColor(text);
        g2.drawString(label, px - tw / 2, py + th / 2 - 2);

        g2.dispose();
    }

    // Advance the pickup along its velocity each tick and cull it once it has
    // left the screen entirely (mirrors Pellet.update's off-screen check).
    @Override
    public void update(double dt) {
        if (vx == 0 && vy == 0) {
            return;
        }
        this.x += vx * dt;
        this.y += vy * dt;

        int radius = RADIUS;
        if (frameW > 0 && frameH > 0) {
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

    @Override
    public double getCenterX() {
        return this.x;
    }

    @Override
    public double getCenterY() {
        return this.y;
    }

    // Position is driven by velocity, so external move deltas are ignored.
    @Override
    public void move(double dx, double dy) {
    }

    @Override
    public boolean isDead() {
        return dead;
    }

    // Mark collected (or culled) so the game loop removes it.
    public void markDead() {
        this.dead = true;
    }
}
