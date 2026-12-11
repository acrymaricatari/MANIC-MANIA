/**
 * SpriteSpawner interface
 * Lets sprites (e.g. enemies) push new sprites (e.g. projectiles) into the
 * game world without knowing about the GamePanel directly.
 *
 * @author Colin Sirait
 * @version December 11, 2026
 */

@FunctionalInterface
public interface SpriteSpawner {

    // Add a new sprite to the game world on the next tick.
    void spawn(Sprite s);
}
