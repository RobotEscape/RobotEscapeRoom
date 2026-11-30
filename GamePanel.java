import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.*;
import java.awt.event.*;
import java.util.Random;

/**
 * The heart of the game. Runs the game loop (about 60 times per second),
 * receives keyboard input, and draws whichever screen (GameState) is active.
 */
public class GamePanel extends JPanel implements ActionListener, KeyListener {
    private static final double MIDNIGHT_SECONDS = 480; // overall clock: 8 minutes = 11:52 PM -> midnight
    private static final String[] NAMES = {"Ivy", "Kalvin", "Clein", "JC", "Penney", "Athelia"};

    private final Input input = new Input();
    private final Timer timer = new Timer(16, this); // ~60 frames per second
    private final Random rand = new Random();
    private long lastTime;

    private GameState state = GameState.TITLE;
    private double stateTime = 0; // seconds since the screen changed (stops accidental double-presses)

    // players
    private Robot p1, p2;
    private int selectingPlayer = 0;      // 0 = player 1 choosing, 1 = player 2 choosing
    private final int[] modelChoice = {0, 1};
    private final int[] nameChoice = {0, 1};

    // progress
    private Room[] rooms;
    private int roomIndex;
    private final int[] code = new int[3];
    private int digitsCollected;
    private int totalStars;
    private int lastStars;
    private double clock; // seconds left until midnight

    // final door keypad
    private String codeEntry = "";
    private String keypadMessage = "";
    private double keypadShake = 0;

    // story text with a typewriter effect
    private String storyTitle = "";
    private String[] storyLines = {};
    private double storyChars = 0;      // how many characters are showing so far

    private static final String[] OPENING_STORY = {
        "Two robots have been scheduled for SCRAPPING at midnight.",
        "",
        "Escape the factory before the clock runs out!",
        "",
        "Every room has a locked door with a RED light.",
        "Beat the room and the light turns GREEN.",
        "Each room gives you 1 digit of the final exit code.",
        "Collect all 3 digits and unlock the factory's exit."
    };
    private static final String[][] BETWEEN_ROOMS = {
        { "The door hisses open. Your power cells are buzzing.",
          "",
          "Ahead is the old assembly maze. The night shift left",
          "4 levers that control the next door...",
          "but the lever order is scrambled every shift.",
          "",
          "Somewhere in the maze, the old terminals still remember it." },
        { "CLANK. The maze door grinds open...",
          "",
          "...and a siren starts wailing. The levers tripped security!",
          "",
          "The hallway ahead is filling with laser beams.",
          "One more room. Stay out of the light." },
        { "You slip past the last laser into the dark.",
          "",
          "There it is: the factory EXIT, glowing at the end of the hall.",
          "A keypad blinks on the door.",
          "",
          "Enter all 3 digits before the clock hits midnight." }
    };

    public GamePanel() {
        setPreferredSize(new Dimension(Room.WIDTH, Room.HEIGHT));
        setBackground(Color.BLACK);
        setFocusable(true);
        addKeyListener(this);
    }

    public void start() {
        requestFocusInWindow();
        lastTime = System.nanoTime();
        timer.start();
    }

    // =========================== GAME LOOP ===========================
    @Override
    public void actionPerformed(ActionEvent e) {
        long now = System.nanoTime();
        double dt = (now - lastTime) / 1_000_000_000.0;
        lastTime = now;
        dt = Math.min(dt, 0.05); // avoid huge jumps if the computer lags

        update(dt);
        input.endFrame();
        repaint();
    }

    private void changeState(GameState newState) {
        state = newState;
        stateTime = 0;
    }

    /** Enter key, but only after the screen has been up for a moment. */
    private boolean enterPressed() {
        boolean pressed = stateTime > 0.4 && input.wasPressed(KeyEvent.VK_ENTER);
        if (pressed) Sound.play(Sound.SELECT);
        return pressed;
    }

    private void startStory(String title, String[] lines, GameState storyState) {
        storyTitle = title;
        storyLines = lines;
        storyChars = 0;
        changeState(storyState);
    }

    /** Typewriter effect. Returns true when the player presses ENTER after all the text is showing. */
    private boolean updateStoryText(double dt) {
        int total = 0;
        for (String line : storyLines) total += line.length();
        int before = (int) storyChars;
        storyChars = Math.min(total, storyChars + dt * 45);
        if ((int) storyChars / 3 != before / 3 && storyChars < total) Sound.play(Sound.TYPE);

        if (stateTime > 0.4 && input.wasPressed(KeyEvent.VK_ENTER)) {
            if (storyChars < total) {
                storyChars = total;   // first ENTER: show all the text
            } else {
                Sound.play(Sound.SELECT);
                return true;          // second ENTER: continue
            }
        }
        return false;
    }

    private void update(double dt) {
        stateTime += dt;
        if (input.wasPressed(KeyEvent.VK_M)) Sound.toggleMute();
        keypadShake = Math.max(0, keypadShake - dt * 40);

        switch (state) {
            case TITLE:
                if (enterPressed()) startStory("11:52 PM - ROBOT FACTORY", OPENING_STORY, GameState.STORY);
                break;

            case STORY:
                if (updateStoryText(dt)) {
                    selectingPlayer = 0;
                    modelChoice[0] = 0;
                    modelChoice[1] = 1;
                    changeState(GameState.CHARACTER_SELECT);
                }
                break;

            case STORY_SCENE:
                if (updateStoryText(dt)) {
                    if (roomIndex < rooms.length) {
                        changeState(GameState.INSTRUCTIONS);
                    } else {
                        codeEntry = "";
                        keypadMessage = "";
                        changeState(GameState.FINAL_DOOR);
                    }
                }
                break;

            case CHARACTER_SELECT:
                updateCharacterSelect();
                break;

            case INSTRUCTIONS:
                if (enterPressed()) {
                    rooms[roomIndex].reset(p1, p2);
                    changeState(GameState.PLAYING);
                }
                break;

            case PLAYING:
                updatePlaying(dt);
                break;

            case ROOM_FAILED:
                if (enterPressed()) {
                    rooms[roomIndex].reset(p1, p2); // restart the CURRENT room only
                    changeState(GameState.PLAYING);
                }
                break;

            case ROOM_CLEARED:
                if (enterPressed()) {
                    roomIndex++;
                    startStory(roomIndex < rooms.length ? "MEANWHILE..." : "THE WAY OUT",
                               BETWEEN_ROOMS[roomIndex - 1], GameState.STORY_SCENE);
                }
                break;

            case FINAL_DOOR:
                updateFinalDoor(dt);
                break;

            case WIN:
            case GAME_OVER:
                if (enterPressed()) changeState(GameState.TITLE);
                break;
        }
    }

    private void updateCharacterSelect() {
        int i = selectingPlayer;
        boolean left  = input.wasPressed(KeyEvent.VK_A) || input.wasPressed(KeyEvent.VK_LEFT);
        boolean right = input.wasPressed(KeyEvent.VK_D) || input.wasPressed(KeyEvent.VK_RIGHT);
        boolean up    = input.wasPressed(KeyEvent.VK_W) || input.wasPressed(KeyEvent.VK_UP);
        boolean down  = input.wasPressed(KeyEvent.VK_S) || input.wasPressed(KeyEvent.VK_DOWN);

        if (left)  modelChoice[i] = nextModel(i, -1);
        if (right) modelChoice[i] = nextModel(i, +1);
        if (up)    nameChoice[i] = (nameChoice[i] - 1 + NAMES.length) % NAMES.length;
        if (down)  nameChoice[i] = (nameChoice[i] + 1) % NAMES.length;
        if (left || right || up || down) Sound.play(Sound.CLICK);

        if (enterPressed()) {
            if (selectingPlayer == 0) {
                selectingPlayer = 1;
                // make sure player 2 doesn't start on the same robot or name as player 1
                if (modelChoice[1] == modelChoice[0]) modelChoice[1] = nextModel(1, +1);
                if (nameChoice[1] == nameChoice[0]) nameChoice[1] = (nameChoice[0] + 1) % NAMES.length;
                stateTime = 0;
            } else {
                startNewGame();
            }
        }
    }

    /** Cycles robot models, skipping the one player 1 already took. */
    private int nextModel(int player, int direction) {
        int m = modelChoice[player];
        do {
            m = (m + direction + 4) % 4;
        } while (player == 1 && m == modelChoice[0]);
        return m;
    }

    private void startNewGame() {
        p1 = new Robot(NAMES[nameChoice[0]], modelChoice[0],
                KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_E);
        p2 = new Robot(NAMES[nameChoice[1]], modelChoice[1],
                KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);

        rooms = new Room[] { new ColorGridRoom(), new LeverMazeRoom(), new LaserRoom() };
        roomIndex = 0;
        for (int i = 0; i < code.length; i++) code[i] = rand.nextInt(10);
        digitsCollected = 0;
        totalStars = 0;
        clock = MIDNIGHT_SECONDS;
        changeState(GameState.INSTRUCTIONS);
    }

    private void updatePlaying(double dt) {
        clock -= dt;
        if (clock <= 0) {
            clock = 0;
            Sound.play(Sound.GAME_OVER);
            changeState(GameState.GAME_OVER);
            return;
        }

        Room room = rooms[roomIndex];
        room.update(input, dt);

        if (room.isFailed()) {
            Sound.play(Sound.FAIL);
            changeState(GameState.ROOM_FAILED);
        } else if (room.isComplete()) {
            Sound.play(Sound.CLEARED);
            digitsCollected++;
            lastStars = room.getStars();
            totalStars += lastStars;
            changeState(GameState.ROOM_CLEARED);
        }
    }

    private void updateFinalDoor(double dt) {
        clock -= dt;
        if (clock <= 0) {
            clock = 0;
            Sound.play(Sound.GAME_OVER);
            changeState(GameState.GAME_OVER);
            return;
        }

        // number keys (top row and number pad)
        for (int d = 0; d <= 9; d++) {
            if ((input.wasPressed(KeyEvent.VK_0 + d) || input.wasPressed(KeyEvent.VK_NUMPAD0 + d))
                    && codeEntry.length() < 3) {
                codeEntry += d;
                keypadMessage = "";
                Sound.play(Sound.BEEP);
            }
        }
        if (input.wasPressed(KeyEvent.VK_BACK_SPACE) && codeEntry.length() > 0) {
            codeEntry = codeEntry.substring(0, codeEntry.length() - 1);
            Sound.play(Sound.CLICK);
        }
        if (enterPressed() && codeEntry.length() == 3) {
            if (codeEntry.equals("" + code[0] + code[1] + code[2])) {
                Sound.play(Sound.WIN);
                changeState(GameState.WIN);
            } else {
                Sound.play(Sound.BUZZ);
                keypadShake = 14;
                clock -= 15;
                keypadMessage = "ACCESS DENIED  (-15 seconds)";
                codeEntry = "";
            }
        }
    }

    // =========================== DRAWING ===========================
    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = (Graphics2D) graphics;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        switch (state) {
            case TITLE:            drawTitle(g); break;
            case STORY:
            case STORY_SCENE:      drawStory(g); break;
            case CHARACTER_SELECT: drawCharacterSelect(g); break;
            case INSTRUCTIONS:     drawInstructions(g); break;
            case PLAYING:          rooms[roomIndex].draw(g); drawHud(g); break;
            case ROOM_FAILED:      drawRoomFailed(g); break;
            case ROOM_CLEARED:     drawRoomCleared(g); break;
            case FINAL_DOOR:       drawFinalDoor(g); break;
            case WIN:              drawWin(g); break;
            case GAME_OVER:        drawGameOver(g); break;
        }
    }

    private void drawTitle(Graphics2D g) {
        drawFactoryBackground(g);
        centerText(g, "ROBOT ESCAPE ROOM", 200, 56, new Color(255, 200, 60));
        centerText(g, "A 2-player factory escape", 250, 20, Color.LIGHT_GRAY);
        drawRobot3D(g, 420, 380, 90, 0);
        drawRobot3D(g, 540, 380, 90, 1);
        blinkText(g, "Press ENTER to start", 500, 24);
    }

    /** Story screens: text types itself out letter by letter. */
    private void drawStory(Graphics2D g) {
        drawFactoryBackground(g);
        centerText(g, storyTitle, 110, 30, new Color(255, 80, 80));

        int remaining = (int) storyChars, total = 0;
        for (int i = 0; i < storyLines.length; i++) {
            String line = storyLines[i];
            total += line.length();
            String shown = line.substring(0, Math.max(0, Math.min(line.length(), remaining)));
            remaining -= line.length();
            // center using the FULL line width so text doesn't slide around while typing
            g.setFont(new Font("Monospaced", Font.BOLD, 18));
            int x = (Room.WIDTH - g.getFontMetrics().stringWidth(line)) / 2;
            g.setColor(Color.WHITE);
            g.drawString(shown, x, 170 + i * 30);
        }

        int m1 = (p1 != null && state == GameState.STORY_SCENE) ? p1.getModel() : 0;
        int m2 = (p2 != null && state == GameState.STORY_SCENE) ? p2.getModel() : 1;
        drawRobot3D(g, 420, 480, 80, m1);
        drawRobot3D(g, 540, 480, 80, m2);

        if (storyChars >= total) blinkText(g, "Press ENTER to continue", 600, 22);
        else centerText(g, "(ENTER to skip)", 600, 14, Color.GRAY);
    }

    private void drawCharacterSelect(Graphics2D g) {
        drawFactoryBackground(g);
        centerText(g, "CHOOSE YOUR ROBOTS", 80, 36, new Color(255, 200, 60));

        for (int i = 0; i < 2; i++) {
            int cx = (i == 0) ? 240 : 720;
            boolean active = (selectingPlayer == i);
            boolean done = (selectingPlayer > i);

            g.setColor(active ? new Color(255, 255, 255, 40) : new Color(0, 0, 0, 80));
            g.fillRoundRect(cx - 190, 120, 380, 400, 20, 20);
            g.setColor(active ? Color.WHITE : Color.GRAY);
            g.drawRoundRect(cx - 190, 120, 380, 400, 20, 20);

            textAt(g, "PLAYER " + (i + 1) + (done ? "  - READY!" : ""), cx, 160, 22, active ? Color.WHITE : Color.GRAY);
            if (i == 1 && selectingPlayer == 0) {
                textAt(g, "(waiting for Player 1)", cx, 320, 16, Color.GRAY);
                continue;
            }
            drawRobot3D(g, cx, 248, 105, modelChoice[i]);
            textAt(g, "<  " + Robot.MODEL_NAMES[modelChoice[i]] + "  >", cx, 360, 22, Robot.MODEL_COLORS[modelChoice[i]]);
            textAt(g, "Name:  " + NAMES[nameChoice[i]], cx, 410, 22, Color.WHITE);
            textAt(g, i == 0 ? "W/S drive  A/D turn  E action" : "UP/DN drive  L/R turn  ENTER action", cx, 470, 14, Color.LIGHT_GRAY);
        }

        centerText(g, "LEFT/RIGHT = robot    UP/DOWN = name    ENTER = confirm", 580, 16, Color.LIGHT_GRAY);
    }

    private void drawInstructions(Graphics2D g) {
        drawFactoryBackground(g);
        Room room = rooms[roomIndex];
        centerText(g, "ROOM " + (roomIndex + 1) + " OF " + rooms.length, 90, 22, Color.LIGHT_GRAY);
        centerText(g, room.getTitle(), 140, 34, new Color(255, 200, 60));
        String[] lines = room.getInstructions();
        for (int i = 0; i < lines.length; i++) centerText(g, lines[i], 220 + i * 36, 18, Color.WHITE);
        centerText(g, p1.getName() + " (left screen): W/S drive, A/D turn, E action", 455, 15, Color.LIGHT_GRAY);
        centerText(g, p2.getName() + " (right screen): UP/DOWN drive, LEFT/RIGHT turn, ENTER action", 478, 15, Color.LIGHT_GRAY);
        centerText(g, "Time until midnight: " + clockText(), 510, 18, new Color(255, 120, 120));
        blinkText(g, "Press ENTER to begin", 570, 22);
    }

    private void drawHud(Graphics2D g) {
        Room room = rooms[roomIndex];
        g.setColor(new Color(15, 15, 20));
        g.fillRect(0, 0, Room.WIDTH, Room.TOP);
        g.setColor(new Color(255, 200, 60));
        g.fillRect(0, Room.TOP - 2, Room.WIDTH, 2);

        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(room.getTitle(), 12, 22);
        g.setColor(room.getTimeLeft() < 10 ? new Color(255, 80, 80) : Color.WHITE);
        g.drawString("Room time: " + (int) Math.ceil(room.getTimeLeft()) + "s", 12, 46);

        g.setColor(clock < 60 ? new Color(255, 80, 80) : new Color(255, 200, 60));
        g.drawString("CLOCK " + clockText(), 560, 22);
        g.setColor(Color.WHITE);
        g.drawString("CODE: " + codeSoFar(), 790, 22);

        room.drawHud(g, 330, 34);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.setColor(Color.GRAY);
        g.drawString(Sound.isMuted() ? "M: sound OFF" : "M: mute", 860, 48);
    }

    private void drawRoomFailed(Graphics2D g) {
        rooms[roomIndex].draw(g);
        drawHud(g);
        g.setColor(new Color(0, 0, 0, 190));
        g.fillRect(0, 0, Room.WIDTH, Room.HEIGHT);
        centerText(g, "ROOM FAILED", 250, 50, new Color(255, 70, 70));
        centerText(g, rooms[roomIndex].getFailReason(), 310, 22, Color.WHITE);
        centerText(g, "Starting over from the beginning of this room...", 350, 18, Color.LIGHT_GRAY);
        blinkText(g, "Press ENTER to try again", 450, 22);
    }

    private void drawRoomCleared(Graphics2D g) {
        drawFactoryBackground(g);
        centerText(g, "ROOM " + (roomIndex + 1) + " CLEARED!", 160, 44, new Color(60, 255, 90));
        centerText(g, "You found a piece of the exit code:", 240, 20, Color.WHITE);
        centerText(g, "" + code[roomIndex], 320, 72, new Color(255, 200, 60));
        drawStars(g, Room.WIDTH / 2, 400, lastStars);
        centerText(g, "Code so far: " + codeSoFar(), 480, 20, Color.WHITE);
        blinkText(g, "Press ENTER to continue", 560, 22);
    }

    private void drawFinalDoor(Graphics2D g) {
        drawFactoryBackground(g);
        centerText(g, "THE FACTORY EXIT", 80, 36, new Color(255, 200, 60));
        centerText(g, "Clock: " + clockText(), 120, 18, clock < 60 ? new Color(255, 80, 80) : Color.WHITE);

        // big door + keypad (shakes when the code is wrong)
        int shakeX = (int) ((rand.nextDouble() - 0.5) * keypadShake);
        g.translate(shakeX, 0);
        g.setColor(new Color(80, 80, 92));
        g.fillRect(330, 150, 300, 360);
        g.setColor(new Color(255, 50, 50));
        g.fillOval(465, 165, 30, 30);
        g.setColor(Color.BLACK);
        g.fillRect(370, 230, 220, 80);
        g.setFont(new Font("Monospaced", Font.BOLD, 54));
        g.setColor(new Color(60, 255, 90));
        StringBuilder shown = new StringBuilder();
        for (int i = 0; i < 3; i++) shown.append(i < codeEntry.length() ? codeEntry.charAt(i) : '_').append(' ');
        g.drawString(shown.toString().trim(), 405, 290);
        g.translate(-shakeX, 0);

        centerText(g, "Type the 3-digit code", 360, 18, Color.WHITE);
        centerText(g, "BACKSPACE = delete   ENTER = submit", 390, 14, Color.LIGHT_GRAY);
        centerText(g, "Code pieces collected: " + codeSoFar(), 450, 16, Color.LIGHT_GRAY);
        if (!keypadMessage.isEmpty()) centerText(g, keypadMessage, 560, 22, new Color(255, 70, 70));
    }

    private void drawWin(Graphics2D g) {
        drawFactoryBackground(g);
        centerText(g, "YOU ESCAPED!", 150, 60, new Color(60, 255, 90));
        centerText(g, p1.getName() + " and " + p2.getName() + " made it out before midnight!", 210, 20, Color.WHITE);
        drawRobot3D(g, 420, 300, 80, p1.getModel());
        drawRobot3D(g, 540, 300, 80, p2.getModel());
        centerText(g, "Time left on the clock: " + (int) clock + " seconds", 400, 20, Color.WHITE);
        centerText(g, "Total LED rating: " + totalStars + " / 9", 440, 20, new Color(255, 200, 60));
        drawStars(g, Room.WIDTH / 2, 480, Math.round(totalStars / 3.0f));
        blinkText(g, "Press ENTER to play again", 580, 22);
    }

    private void drawGameOver(Graphics2D g) {
        g.setColor(new Color(40, 0, 0));
        g.fillRect(0, 0, Room.WIDTH, Room.HEIGHT);
        centerText(g, "12:00 AM", 200, 60, new Color(255, 70, 70));
        centerText(g, "The clock struck midnight. Both robots were scrapped.", 280, 22, Color.WHITE);
        centerText(g, "Rooms cleared: " + digitsCollected + " / 3", 330, 20, Color.LIGHT_GRAY);
        blinkText(g, "Press ENTER to return to the title screen", 480, 22);
    }

    // =========================== HELPERS ===========================
    private String clockText() {
        int passed = (int) (3600 - Math.ceil(clock)); // seconds after 11:00 PM
        if (clock <= 0) return "12:00:00 AM";
        return String.format("11:%02d:%02d PM", passed / 60, passed % 60);
    }

    private String codeSoFar() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 3; i++) sb.append(i < digitsCollected ? "" + code[i] : "_").append(" ");
        return sb.toString().trim();
    }

    private void drawFactoryBackground(Graphics2D g) {
        g.setColor(new Color(25, 26, 32));
        g.fillRect(0, 0, Room.WIDTH, Room.HEIGHT);
        g.setColor(new Color(35, 37, 45));
        for (int x = -Room.HEIGHT; x < Room.WIDTH; x += 60) {
            g.drawLine(x, Room.HEIGHT, x + Room.HEIGHT, 0); // diagonal hazard lines
        }
    }

    /**
     * Draws one robot in 3D for menus, standing on a small platform.
     * (cx, cy) = where its middle goes on screen, size = roughly how tall it looks.
     */
    private void drawRobot3D(Graphics2D g, int cx, int cy, int size, int model) {
        double t = System.currentTimeMillis() / 1000.0 + model * 1.7; // each model moves a bit differently
        double spin = Math.sin(t * 0.6) * 45;                         // camera sways side to side
        Scene s = new Scene(spin, 75, 120, 0, 24, 0, size * 2.6, cx, cy);
        s.addBox(-25, -25, 50, 50, -6, 6, new Color(90, 95, 110)); // platform
        Robot.Pose pose = new Robot.Pose();
        pose.idle(t);
        Robot.addModel(s, 0, 0, model, pose);
        s.render(g);
    }

    /** Stars drawn as little LEDs: lit = yellow, unlit = gray. */
    private void drawStars(Graphics2D g, int cx, int y, int count) {
        for (int i = 0; i < 3; i++) {
            int x = cx - 75 + i * 55;
            g.setColor(i < count ? new Color(255, 210, 60) : new Color(70, 70, 80));
            g.fillOval(x, y, 40, 40);
            g.setColor(Color.WHITE);
            g.drawOval(x, y, 40, 40);
        }
    }

    private void centerText(Graphics2D g, String text, int y, int size, Color color) {
        textAt(g, text, Room.WIDTH / 2, y, size, color);
    }

    private void textAt(Graphics2D g, String text, int cx, int y, int size, Color color) {
        g.setFont(new Font("Monospaced", Font.BOLD, size));
        g.setColor(color);
        int w = g.getFontMetrics().stringWidth(text);
        g.drawString(text, cx - w / 2, y);
    }

    private void blinkText(Graphics2D g, String text, int y, int size) {
        if ((System.currentTimeMillis() / 500) % 2 == 0) centerText(g, text, y, size, Color.WHITE);
    }

    // =========================== KEYBOARD ===========================
    @Override public void keyPressed(KeyEvent e)  { input.press(e.getKeyCode()); }
    @Override public void keyReleased(KeyEvent e) { input.release(e.getKeyCode()); }
    @Override public void keyTyped(KeyEvent e)    { }
}
