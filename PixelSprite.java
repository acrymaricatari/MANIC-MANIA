import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * PixelSprite class
 * An example sprite class that reads from a PNG file and has a default animation
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

class PixelSprite implements Sprite {

    // x y coordinate
    protected double x;
    protected double y;
    // Movement speed in pixels per timer tick
    private static final int SPEED = 8;
    // Most recent frame dimensions, used to keep the sprite on-screen
    protected int frameW = 0;
    protected int frameH = 0;
    // Size multiplier applied to the base display size (1 = normal, 3 = three times bigger)
    protected int displayW = 0;
    protected int displayH = 0;
    // Image to be rendered
    private BufferedImage image;
    // Whether to render the hitbox circle (true only for the player)
    private final boolean showHitbox;
    // Size multiplier applied to the base display size (1 = normal, 3 = three times bigger)
    private final int scale;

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
        this.x = x;
        this.y = y;
        this.showHitbox = showHitbox;
        this.scale = scale;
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
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(image, px, py, this.displayW, this.displayH, null);

        // Draw a tiny circular hitbox in the middle of the sprite (red fill, white outline)
        // Only shown for sprites created with showHitbox = true (the player)
        if (showHitbox) {
            int cx = px + displayW / 2;
            int cy = py + displayH / 2;
            int radius = 6;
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
}
