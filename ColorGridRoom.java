import java.awt.*;

/*
 * ROOM 1 - The Glitching Color Grid
 *
 * Rules:
 *  - Each player has a TARGET COLOR, shown in a big banner on their screen.
 *  - Stepping on your target color charges the door (+8%).
 *  - Stepping on your PARTNER'S target color drains it (-10%).
 *  - The other 2 colors are decoys (-3%).
 *  - Every 10 seconds both target colors CHANGE (with a 3-2-1 warning).
 *  - The floor scrambles faster as the charge goes up.
 *  - Every 5 correct steps, gravity flips (the screen turns upside down).
 *  - Reach 100% charge to unlock the door.
 */
public class ColorGridRoom extends Room {
    private static final int TILE = 64;          // size of one tile in pixels
    private static final int COLS = 13;          // 13 tiles across (the rest is the door area)
    private static final int ROWS = 9;           // 9 tiles down
    private static final int NUM_COLORS = 4;     // red, blue, green, yellow
    private static final double COLOR_CHANGE_TIME = 10.0; // seconds between target color changes
    private static final String[] COLOR_NAMES = {"RED", "BLUE", "GREEN", "YELLOW"};

    private int[][] grid = new int[ROWS][COLS];  // each tile holds a color number 0-3
    private double[][] tileFlash = new double[ROWS][COLS]; // how bright a stepped-on tile glows (1 -> 0)

    private double charge;            // shared door charge, 0 to 100
    private double scrambleTimer;     // seconds until the floor scrambles again
    private double colorChangeTimer;  // seconds until the target colors change
    private int correctSteps;         // counter: correct tiles stepped on (for gravity flips)
    private int targetP1, targetP2;   // each player's current target color (0-3)
    private int lastTileP1, lastTileP2; // last tile each robot stood on (so standing still doesn't score)
    private int lastWarningSecond;    // so each 3-2-1 warning beep plays only once

    public ColorGridRoom() {
        super(75); // 75 second room timer
    }

    @Override
    public String getTitle() {
        return "Room 1: The Glitching Grid";
    }

    @Override
    public String[] getInstructions() {
        return new String[] {
            "The factory floor is glitching! Look at the banner at the top of YOUR screen.",
            "It tells you your TARGET COLOR. Step on that color to charge the door (+8%).",
            "Your partner's target color DRAINS charge (-10%). The other colors: -3%.",
            "Every 10 seconds both target colors CHANGE - watch the countdown!",
            "Every 5 correct tiles, GRAVITY FLIPS: your screen turns upside down!",
            "Reach 100% charge together to unlock the door. You have 75 seconds."
        };
    }

    // ===================== SETUP =====================

    @Override
    protected void setupRoom() {
        charge = 0;
        correctSteps = 0;
        tileFlash = new double[ROWS][COLS];
        lastWarningSecond = -1;

        // pick starting target colors (different from each other)
        targetP1 = (int) (Math.random() * NUM_COLORS);
        targetP2 = pickNewColor(-1, targetP1);
        colorChangeTimer = COLOR_CHANGE_TIME;

        scramble();
        scrambleTimer = scrambleInterval();

        p1.setStart(100, 250);
        p2.setStart(100, 380);
        lastTileP1 = tileUnder(p1);
        lastTileP2 = tileUnder(p2);
    }

    /**
     * Picks a random color that is NOT the old color and NOT the partner's color.
     * Keeps trying (while loop) until it finds one that works.
     */
    private int pickNewColor(int oldColor, int partnerColor) {
        int newColor = (int) (Math.random() * NUM_COLORS);
        while (newColor == oldColor || newColor == partnerColor) {
            newColor = (int) (Math.random() * NUM_COLORS);
        }
        return newColor;
    }

    /** Gives every tile a random color (nested loops over rows and columns). */
    private void scramble() {
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                grid[r][c] = (int) (Math.random() * NUM_COLORS);
            }
        }
    }

    /** Seconds between scrambles: 1.6 at 0% charge, down to 0.7 at 100% charge. */
    private double scrambleInterval() {
        return 1.6 - 0.9 * (charge / 100.0);
    }

    /** Returns the tile number under the robot's center, or -1 if it's off the grid. */
    private int tileUnder(Robot r) {
        int col = (int) (r.getCenterX() / TILE);
        int row = (int) ((r.getCenterY() - TOP) / TILE);
        if (col < 0 || col >= COLS || row < 0 || row >= ROWS) {
            return -1;
        }
        return row * COLS + col;
    }

    // ===================== EVERY FRAME =====================

    @Override
    protected void updateRoom(Input in, double dt) {
        if (unlocked) {
            return; // door already open: nothing left to do
        }

        // 1. scramble the floor when its timer runs out
        scrambleTimer -= dt;
        if (scrambleTimer <= 0) {
            scramble();
            scrambleTimer = scrambleInterval();
        }

        // 2. change the target colors every 10 seconds (beep on 3, 2, 1)
        updateColorChange(dt);

        // 3. fade the glow on stepped-on tiles
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                tileFlash[r][c] = Math.max(0, tileFlash[r][c] - dt * 3);
            }
        }

        // 4. score each robot's step
        lastTileP1 = checkStep(p1, targetP1, targetP2, lastTileP1);
        lastTileP2 = checkStep(p2, targetP2, targetP1, lastTileP2);

        // 5. unlock at full charge
        if (charge >= 100) {
            charge = 100;
            unlock();
        }
    }

    /** Counts down to the next color change, warns at 3-2-1, then picks new target colors. */
    private void updateColorChange(double dt) {
        colorChangeTimer -= dt;
        int secondsLeft = (int) Math.ceil(colorChangeTimer);

        if (secondsLeft <= 3 && secondsLeft > 0 && secondsLeft != lastWarningSecond) {
            Sound.play(Sound.BEEP);
            lastWarningSecond = secondsLeft;
        }

        if (colorChangeTimer <= 0) {
            int oldP1 = targetP1;
            targetP1 = pickNewColor(oldP1, targetP2);
            targetP2 = pickNewColor(targetP2, targetP1);
            colorChangeTimer = COLOR_CHANGE_TIME;
            lastWarningSecond = -1;
            Sound.play(Sound.SELECT);
            flash(Color.WHITE);
            showMessage("COLORS CHANGED! Check your banner!");
        }
    }

    /**
     * Scores a robot only when it steps onto a NEW tile.
     * Returns the tile it's on now (which becomes its "last tile").
     */
    private int checkStep(Robot me, int myTarget, int partnerTarget, int lastTile) {
        int tile = tileUnder(me);
        if (tile == -1 || tile == lastTile) {
            return tile; // off the grid, or still on the same tile
        }

        int row = tile / COLS;
        int col = tile % COLS;
        int color = grid[row][col];
        double tileX = col * TILE + TILE / 2.0;
        double tileZ = TOP + row * TILE + TILE / 2.0;
        tileFlash[row][col] = 1;

        if (color == myTarget) {
            // correct color
            charge += 8;
            correctSteps++;
            playRisingBlip();
            popup("+8", tileX, tileZ, new Color(120, 255, 140));
            burst(tileX, 2, tileZ, Robot.MODEL_COLORS[myTarget], 10, 90);
            if (correctSteps % 5 == 0) {
                flipGravity();
            }
        } else if (color == partnerTarget) {
            // partner's color: big penalty
            charge -= 10;
            Sound.play(Sound.BUZZ);
            popup("-10", tileX, tileZ, new Color(255, 80, 80));
            shake(6);
            flash(new Color(255, 40, 40));
            showMessage(me.getName() + " stepped on " + COLOR_NAMES[partnerTarget] + " - that's the partner's color! -10%");
        } else {
            // decoy color: small penalty
            charge -= 3;
            Sound.play(Sound.SOFT_BLIP);
            popup("-3", tileX, tileZ, new Color(180, 180, 190));
        }

        if (charge < 0) {
            charge = 0; // never below 0
        }
        return tile;
    }

    /** The blip gets higher as the charge goes up. */
    private void playRisingBlip() {
        int pitch = (int) (charge / 100 * Sound.RISING_BLIPS.length);
        if (pitch > Sound.RISING_BLIPS.length - 1) {
            pitch = Sound.RISING_BLIPS.length - 1;
        }
        Sound.play(Sound.RISING_BLIPS[pitch]);
    }

    /** Flips gravity for BOTH robots (their screens turn upside down). */
    private void flipGravity() {
        p1.toggleFlipped();
        p2.toggleFlipped();
        Sound.play(Sound.FLIP);
        shake(8);
        flash(Color.MAGENTA);
        if (p1.isFlipped()) {
            showMessage("GRAVITY FLIP! Left and right are reversed!");
        } else {
            showMessage("GRAVITY FLIP! Back to normal!");
        }
    }

    // ===================== DRAWING (calls the 3D engine) =====================

    @Override
    protected void addFloor(Scene s) {
        s.addFloorRect(0, TOP, WIDTH, HEIGHT - TOP, 0, new Color(25, 26, 32)); // dark base
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                Color tileColor = Robot.MODEL_COLORS[grid[r][c]];
                if (unlocked) {
                    tileColor = tileColor.darker().darker(); // floor powers down once solved
                } else if (tileFlash[r][c] > 0) {
                    tileColor = blend(tileColor, Color.WHITE, tileFlash[r][c] * 0.7); // glow when stepped on
                }
                s.addFloorRect(c * TILE + 3, TOP + r * TILE + 3, TILE - 6, TILE - 6, 0.5, tileColor);
            }
        }
    }

    // low railings between the grid and the door area (with a gap in the middle)
    private final Rectangle rail1 = new Rectangle(COLS * TILE + 4, TOP, 6, 220);
    private final Rectangle rail2 = new Rectangle(COLS * TILE + 4, HEIGHT - 220, 6, 220);

    @Override
    public boolean isBlocked(Rectangle r) {
        return rail1.intersects(r) || rail2.intersects(r);
    }

    @Override
    protected void addObjects(Scene s) {
        Color railColor = new Color(90, 95, 110);
        s.addBox(rail1.x, rail1.y, rail1.width, rail1.height, 0, 18, railColor);
        s.addBox(rail2.x, rail2.y, rail2.width, rail2.height, 0, 18, railColor);
    }

    /**
     * The big banner at the top of each player's screen:
     * "STEP ON: BLUE" with a color swatch, plus a bar counting down to the next change.
     */
    @Override
    protected void drawOverlay(Graphics2D g, Scene s, Robot viewer) {
        if (unlocked) {
            return;
        }
        int myTarget;
        int left;
        if (viewer == p1) {
            myTarget = targetP1;
            left = 0;
        } else {
            myTarget = targetP2;
            left = WIDTH / 2;
        }
        Color c = Robot.MODEL_COLORS[myTarget];
        int x = left + 110, y = TOP + 8, w = 260, h = 58;

        // banner box with a thick border in the target color
        g.setColor(new Color(0, 0, 0, 200));
        g.fillRoundRect(x, y, w, h, 14, 14);
        g.setStroke(new BasicStroke(4));
        g.setColor(c);
        g.drawRoundRect(x, y, w, h, 14, 14);
        g.setStroke(new BasicStroke(1));

        // color swatch + words
        g.fillRoundRect(x + 12, y + 10, 38, 38, 8, 8);
        g.setFont(new Font("Monospaced", Font.BOLD, 13));
        g.setColor(Color.WHITE);
        g.drawString("STEP ON:", x + 62, y + 22);
        g.setFont(new Font("Monospaced", Font.BOLD, 24));
        g.setColor(c);
        g.drawString(COLOR_NAMES[myTarget], x + 62, y + 46);

        // countdown bar until the colors change (flashes in the last 3 seconds)
        double fraction = colorChangeTimer / COLOR_CHANGE_TIME;
        boolean warning = colorChangeTimer < 3;
        g.setColor(new Color(60, 60, 70));
        g.fillRect(x + 12, y + h - 6, w - 24, 4);
        if (warning) {
            g.setColor(Color.WHITE);
            g.setFont(new Font("Monospaced", Font.BOLD, 12));
            g.drawString("CHANGING IN " + (int) Math.ceil(colorChangeTimer) + "...", x + 150, y + 22);
        } else {
            g.setColor(c);
        }
        g.fillRect(x + 12, y + h - 6, (int) ((w - 24) * fraction), 4);
    }

    /** Mixes color a toward color b by amount t (0 = all a, 1 = all b). */
    private static Color blend(Color a, Color b, double t) {
        int red = (int) (a.getRed() + (b.getRed() - a.getRed()) * t);
        int green = (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int blue = (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return new Color(red, green, blue);
    }

    @Override
    public void drawHud(Graphics2D g, int x, int y) {
        drawBar(g, x, y, "DOOR CHARGE", charge, new Color(60, 255, 90));
    }
}
