/**
 * Enemy class
 * A PixelSprite that moves on its own: drifting mostly horizontally with a
 * gentle vertical bob, while staying in a band near the top of the screen.
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

class Enemy extends PixelSprite {

    // Per-tick velocity. Horizontal is intentionally larger than vertical.
    private double vx;
    private double vy;

    // Vertical band (fraction of frame height) the enemy stays within, near the top.
    private static final double TOP_MIN = 0.04;
    private static final double TOP_MAX = 0.18;

    // Pixels the enemy keeps between itself and the side walls before turning.
    private static final int SIDE_MARGIN = 40;

    public Enemy(String filename, int x, int y, int scale) {
        super(filename, x, y, false, scale);
        // Slow movement: a few pixels per tick, more horizontal than vertical.
        this.vx = 1.5;
        this.vy = 0.6;
    }

    // Called by the game loop each tick to move the enemy and bounce within the top band.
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
    }
}
