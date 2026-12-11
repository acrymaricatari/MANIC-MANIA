/**
 * SpriteSpawner interface
 * Lets sprites (e.g. enemies) push new sprites (e.g. projectiles) into the
 * game world without knowing about the GamePanel directly.
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

@FunctionalInterface
public interface SpriteSpawner {

    // Add a new sprite to the game world on the next tick.
    void spawn(Sprite s);
}
