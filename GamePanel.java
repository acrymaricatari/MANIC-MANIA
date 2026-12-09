import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;

/**
 * GamePanel class
 * A class that extends JPanel
 * Constructor sets background color, initializes the sprite array, and starts an animation timer
 *
 * @author Purdue CS
 * @version April 10, 2026
 */

class GamePanel extends JPanel {
    // A list that contains the sprites to be animated
    private final ArrayList<Sprite> sprites;
    // The sprite the keyboard controls (first player sprite added)
    private Sprite player;
    // Set of currently pressed key codes
    private final Set<Integer> keysDown = new HashSet<>();
    // Timestamp of the previous game tick, used for delta-time movement
    private long lastFrameNs = System.nanoTime();
    // The original fixed tick interval (ms) that speeds were tuned for
    private static final double BASE_TICK_MS = 64.0;
    // New, faster target tick interval (ms) for smoother animation (~60fps)
    private static final int TICK_MS = 16;

    public GamePanel(Color color) {
        sprites = new ArrayList<>();
        setFocusable(true);
        setBackground(color);

        // Bind movement keys through Swing key bindings (focus-independent).
        // Each key toggles a pressed-state flag; the timer reads the flags,
        // giving smooth held-key movement without the AWT text-input path.
        int[] keys = {
            KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_UP, KeyEvent.VK_DOWN,
            KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_W, KeyEvent.VK_S
        };

        InputMap pressed = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        InputMap released = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap actions = getActionMap();

        for (int key : keys) {
            pressed.put(KeyStroke.getKeyStroke(key, 0, false), "press-" + key);
            released.put(KeyStroke.getKeyStroke(key, 0, true), "release-" + key);
            actions.put("press-" + key, new SetKeyAction(key, true));
            actions.put("release-" + key, new SetKeyAction(key, false));
        }

        // Run the game loop at a higher, smoother frame rate (~60fps).
        // Movement is scaled by elapsed time so speeds match the original 64ms feel.
        new Timer(TICK_MS, e -> {
            long nowNs = System.nanoTime();
            double dtMs = (nowNs - lastFrameNs) / 1_000_000.0;
            lastFrameNs = nowNs;
            // dt == 1.0 means "one original 64ms tick" worth of movement.
            double dt = dtMs / BASE_TICK_MS;
            // Clamp to avoid large jumps if the loop is paused (e.g. window drag).
            if (dt > 4.0) {
                dt = 4.0;
            }

            updatePlayer(dt);
            // Let each sprite run its own per-frame logic (e.g. enemies move themselves)
            for (Sprite s : sprites) {
                s.update(dt);
            }
            repaint();
        }).start();
    }

    // Action that adds/removes a key code from the pressed set
    private class SetKeyAction extends AbstractAction {
        private final int keyCode;
        private final boolean isDown;

        SetKeyAction(int keyCode, boolean isDown) {
            this.keyCode = keyCode;
            this.isDown = isDown;
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            if (isDown) {
                keysDown.add(keyCode);
            } else {
                keysDown.remove(keyCode);
            }
        }
    }

    // Method to add sprites to the game panel
    public void addSprite(Sprite s) {
        this.sprites.add(s);
        // First sprite added becomes the keyboard-controlled player
        if (this.player == null) {
            this.player = s;
        }
    }

    // Move the player based on currently held keys (arrows + WASD).
    // dt scales the per-tick step so speed stays constant at the higher frame rate.
    private void updatePlayer(double dt) {
        if (player == null) {
            return;
        }
        int speed = PixelSprite.getSpeed();
        double dx = 0;
        double dy = 0;

        if (keysDown.contains(KeyEvent.VK_LEFT) || keysDown.contains(KeyEvent.VK_A)) {
            dx -= speed;
        }
        if (keysDown.contains(KeyEvent.VK_RIGHT) || keysDown.contains(KeyEvent.VK_D)) {
            dx += speed;
        }
        if (keysDown.contains(KeyEvent.VK_UP) || keysDown.contains(KeyEvent.VK_W)) {
            dy -= speed;
        }
        if (keysDown.contains(KeyEvent.VK_DOWN) || keysDown.contains(KeyEvent.VK_S)) {
            dy += speed;
        }

        dx *= dt;
        dy *= dt;
        player.move(dx, dy);
    }

    // Method that loops through all sprites and draws them every time repaint is called by the timer
    protected void paintComponent(Graphics g) {
        // This super call is required!
        super.paintComponent(g);
        // Loop through sprites and call draw on each
        for (Sprite s : sprites) {
            s.draw((Graphics2D) g, s.getX(), s.getY(), getWidth(), getHeight());
        }
    }

}
