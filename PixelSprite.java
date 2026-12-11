import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * PixelSprite class
 * An example sprite class that reads from a PNG file and has a default animation
 *
 * @author Colin Sirait
 * @version December 11, 2026
 */

class PixelSprite implements Sprite {

    // x y coordinate
    protected double x;
    protected double y;
    // Movement speed in pixels per timer tick
    private static final int SPEED = 8;
    // Radius (in pixels) of the player's circular hitbox. Shared so other
    // elements (e.g. pellets) can mirror exactly the same size.
    public static final int HITBOX_RADIUS = 6;
    // Most recent frame dimensions, used to keep the sprite on-screen
    protected int frameW = 0;
    protected int frameH = 0;
    // Size multiplier applied to the base display size (1 = normal, 3 = three times bigger)
    protected int displayW = 0;
    protected int displayH = 0;
    // Image to be rendered
    private BufferedImage image;
    // Optional multi-frame animation: `animFrames` are cycled during the active
    // (attack) phase; `idleImage` is the single frame shown during pauses. When
    // `idleMode` is true and an idle frame is set, the idle image is drawn;
    // otherwise the attack frames cycle on a fixed cadence.
    private BufferedImage[] animFrames;
    private BufferedImage idleImage;
    private boolean idleMode = false;
    private int frameIdx = 0;
    private long lastAnimMs = 0;
    private double animTimerMs = 0.0;
    private static final double FRAME_INTERVAL_MS = 200.0;
    // Whether to render the hitbox circle (true only for the player)
    private final boolean showHitbox;
    // Size multiplier applied to the base display size (1 = normal, 3 = three times bigger)
    private final int scale;
    // When true, the sprite snaps to the bottom-center of the frame on its first
    // draw (once the frame size is known), then behaves normally. Used for the player.
    private final boolean anchorBottomCenter;
    // Guards the one-time bottom-center snap so it only happens on the first draw.
    private boolean anchored = false;

    /*
     * PixelSprite constructor - takes an image filename, reads the image file and stores it.
     * Sets starting x and y values. Hitbox is hidden by default.
     */
    public PixelSprite(String filename, int x, int y) {
        this(filename, x, y, false);
    }

    /*
     * PixelSprite constructor with hitbox control
     * showHitbox true renders the red/white circle (use for the player)
     */
    public PixelSprite(String filename, int x, int y, boolean showHitbox) {
        this(filename, x, y, showHitbox, 1);
    }

    /*
     * PixelSprite constructor with hitbox and size control
     * scale multiplies the base display size (e.g. 3 renders three times bigger)
     */
    public PixelSprite(String filename, int x, int y, boolean showHitbox, int scale) {
        this(filename, x, y, showHitbox, scale, false);
    }

    /*
     * PixelSprite constructor with hitbox, size, and bottom-center anchor control.
     * anchorBottomCenter true places the sprite at the bottom-center of the screen
     * on its first draw, using the real frame size once it becomes known.
     */
    public PixelSprite(String filename, int x, int y, boolean showHitbox, int scale,
            boolean anchorBottomCenter) {
        this.x = x;
        this.y = y;
        this.showHitbox = showHitbox;
        this.scale = scale;
        this.anchorBottomCenter = anchorBottomCenter;
        try {
            image = ImageIO.read(new File(filename));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /*
     * Overrides interface draw method
     * Updates x and y, calculates scale, and performs animation
     * You can set up scale such that all images are the same size if desired
     * You can also use multiple images to create animation loops!
     * You should try out multiple approaches
     */
    @Override
    public void draw(Graphics2D g, double xx, double yy, int frameW, int frameH) {
        //update x and y
        this.x = xx;
        this.y = yy;

        //remember the frame size so movement can keep the sprite on-screen
        this.frameW = frameW;
        this.frameH = frameH;

        // Convert to int for draw image
        int px = (int) x;
        int py = (int) y;

        // Draw the image scaled down to a small fixed size (no animation bobbing)
        this.displayW = (frameW / 8) * this.scale;
        this.displayH = this.displayW;

        // On the first draw (now that the real frame size is known), snap the player
        // to the bottom-center of the screen.
        if (anchorBottomCenter && !anchored && frameW > 0 && frameH > 0) {
            this.x = (frameW - this.displayW) / 2.0;
            this.y = frameH - this.displayH;
            px = (int) this.x;
            py = (int) this.y;
            anchored = true;
        }

        // Pick the frame to render: the static idle image while paused, otherwise
        // advance and draw the current attack-animation frame.
        BufferedImage img = image;
        if (animFrames != null && animFrames.length > 0) {
            if (idleMode && idleImage != null) {
                img = idleImage;
            } else {
                long now = System.currentTimeMillis();
                if (lastAnimMs != 0) {
                    animTimerMs += (now - lastAnimMs);
                    while (animTimerMs >= FRAME_INTERVAL_MS) {
                        animTimerMs -= FRAME_INTERVAL_MS;
                        frameIdx = (frameIdx + 1) % animFrames.length;
                    }
                }
                lastAnimMs = now;
                img = animFrames[frameIdx];
            }
        }

        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(img, px, py, this.displayW, this.displayH, null);

        // Draw a tiny circular hitbox in the middle of the sprite (red fill, white outline)
        // Only shown for sprites created with showHitbox = true (the player)
        if (showHitbox) {
            int cx = px + displayW / 2;
            int cy = py + displayH / 2;
            int radius = HITBOX_RADIUS;
            g.setColor(Color.RED);
            g.fillOval(cx - radius, cy - radius, radius * 2, radius * 2);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(2f));
            g.drawOval(cx - radius, cy - radius, radius * 2, radius * 2);
        }
    }

    // Method to get x value for draw
    @Override
    public double getX() {
        return this.x;
    }

    // Method to get y value for draw
    @Override
    public double getY() {
        return this.y;
    }

    // Center of the displayed sprite on screen
    @Override
    public double getCenterX() {
        return this.x + this.displayW / 2.0;
    }

    @Override
    public double getCenterY() {
        return this.y + this.displayH / 2.0;
    }

    // Move the sprite by a pixel delta, clamped so it stays on-screen
    @Override
    public void move(double dx, double dy) {
        this.x += dx;
        this.y += dy;

        // keep the sprite roughly inside the frame once we know its size
        if (frameW > 0 && frameH > 0 && displayW > 0) {
            if (this.x < 0) {
                this.x = 0;
            } else if (this.x > frameW - displayW) {
                this.x = frameW - displayW;
            }
            if (this.y < 0) {
                this.y = 0;
            } else if (this.y > frameH - displayH) {
                this.y = frameH - displayH;
            }
        }
    }

    // Number of pixels the sprite moves per key press
    public static int getSpeed() {
        return SPEED;
    }

    // Set the attack-animation frames to cycle through (ignored when paused).
    public void setAnimationFrames(BufferedImage[] frames) {
        this.animFrames = frames;
        this.frameIdx = 0;
        this.animTimerMs = 0.0;
        this.lastAnimMs = 0;
    }

    // Record the currently loaded image (the idle frame) so it can be shown while
    // the sprite is paused. Call after the idle image has been loaded.
    public void markIdleFrame() {
        this.idleImage = this.image;
    }

    // Toggle between the animated attack phase (false) and the static idle phase (true).
    public void setIdleMode(boolean idle) {
        this.idleMode = idle;
    }

    // Load a run of numbered frame files: prefix + "1" + ext ... prefix + count + ext.
    // Any file that fails to load yields a null entry (the caller should check).
    public static BufferedImage[] loadFrames(String prefix, String ext, int count) {
        BufferedImage[] out = new BufferedImage[count];
        for (int j = 1; j <= count; j++) {
            try {
                out[j - 1] = ImageIO.read(new File(prefix + j + ext));
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return out;
    }

    // Displayed width/height (in pixels) of the sprite after scaling, used for
    // bounding-box collision tests against projectiles.
    public int getDisplayW() {
        return displayW;
    }

    public int getDisplayH() {
        return displayH;
    }
}
