import javax.swing.JFrame;

/**
 * Robot Escape Room - entry point.
 * Creates the window and puts the GamePanel inside it.
 */
public class Main {
    public static void main(String[] args) {
        JFrame frame = new JFrame("Robot Escape Room");
        GamePanel panel = new GamePanel();
        frame.add(panel);
        frame.pack();                       // size the window to fit the panel
        frame.setResizable(false);
        frame.setLocationRelativeTo(null);  // center on screen
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setVisible(true);
        panel.start();
    }
}
