import java.awt.*;
import javax.swing.*;

/**
 * Main class
 * Creates the SwingUtilities invoke later
 * Initializes the GamePanel object and adds sprites
 *
 * @author Colin Sirait
 * @version December 11, 2026
 */

public class Main {

    // Main method for the program
    public static void main(String[] args) {
        // Run the GUI
        createGUI();
    }

    /*
     * Declares the invokeLater()
     * Sets up the JFrame and GamePanel
     * Adds sprites to the GamePanel
     */
    private static void createGUI() {
        SwingUtilities.invokeLater(() -> {
            // Initialize JFrame
            JFrame frame = new JFrame("MANIC MANIA");

            // Initialize GamePanel to be a dark green
            GamePanel panel = new GamePanel(Color.decode("#000000"));

            // Define the player (shared across levels) and the sequence of boss
            // levels, then build the first one. On game over, pressing Enter restarts
            // from level 1; defeating a boss shows a level-complete screen whose Enter
            // advances to the next level.
            panel.definePlayer("sprites/player1.png", 50, 50, true, 1, true);
            panel.addLevel("sprites/spiralmaidenIDLE.png", 250, 40, 2,
                    "Spiral Maiden", 500, false, 1.0, false);
            panel.addLevel("sprites/emeraldqueenIDLE.png", 250, 40, 2,
                    "Emerald Queen", 550, true, 1.5, true);
            panel.addLevel("sprites/stormweeperIDLE.png", 250, 40, 2,
                    "Storm Sweeper", 600, true, 2.0, false, true, 3, 1.5);
            panel.buildWorld();

            // Set up the frame parameters and make visible
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setSize(440, 680);
            frame.setLocationRelativeTo(null);
            frame.add(panel);
            frame.setVisible(true);
        });
    }
}
