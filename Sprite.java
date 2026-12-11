import java.awt.*;

/**
 * Interface Sprite
 * Default methods to implement 2d sprite objects
 *
 * @author Colin Sirait
 * @version December 11, 2026
 */

public interface Sprite {

    // Draw method -> allows inheritors to call draw
    void draw(Graphics2D g, double x, double y, int frameW, int frameH);

    // Allows inheritors to have getX and Y methods
    double getX();

    double getY();

    // Move the sprite by a pixel delta (dx, dy)
    void move(double dx, double dy);

    // Per-frame logic hook, called by the game loop before drawing (no-op by default).
    // dt is the elapsed time in seconds since the previous frame.
    default void update(double dt) {
    }

    // Center of the sprite in screen coordinates. Defaults to (x, y); PixelSprite
    // overrides this to account for the displayed image size.
    default double getCenterX() {
        return getX();
    }

    default double getCenterY() {
        return getY();
    }

    // If true, the game loop should remove this sprite next tick. Defaults to false.
    default boolean isDead() {
        return false;
    }
}
