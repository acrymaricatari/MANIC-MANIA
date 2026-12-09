import java.awt.*;

/**
 * Interface Sprite
 * Default methods to implement 2d sprite objects
 *
 * @author Purdue CS
 * @version April 10, 2026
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
}
