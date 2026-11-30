import java.awt.*;

/*
 * ROOM 1 - The Glitching Color Grid
 *
 * Rules:
 *  - The room has 5 ROUNDS.
 *  - Each round, every player gets a TARGET COLOR (shown in a big banner on their screen)
 *    and a brand-new random grid.
 *  - Both players must be standing on their target color before the round timer runs out.
 *  - Round timer: 10 seconds, then 1 second less every round (10, 9, 8, 7, 6).
 *  - If both players make it early, the next round starts right away.
 *  - If anyone is NOT on their color when time runs out, the room fails and restarts.
 *  - Driving onto your PARTNER'S color costs 1 second.
 *  - Gravity flips at the start of rounds 3 and 5 (the screen turns upside down).
 *  - Finish all 5 rounds to unlock the door.
 */
public class ColorGridRoom extends Room {
    private static final int TILE = 64;           // size of one tile in pixels
    private static final int COLS = 13;           // 13 tiles across (the rest is the door area)
    private static final int ROWS = 9;            // 9 tiles down
    private static final int NUM_COLORS = 4;      // red, blue, green, yellow
    private static final int TOTAL_ROUNDS = 5;
    private static final double FIRST_ROUND_TIME = 10.0; // seconds in round 1
    private static final double TIME_DROP = 1.0;  // each round is this many seconds shorter
    private static final String[] COLOR_NAMES = {"RED", "BLUE", "GREEN", "YELLOW"};

    private int[][] grid = new int[ROWS][COLS];   // each tile holds a color number 0-3
    private double[][] tileFlash = new double[ROWS][COLS]; // glow on stepped-on tiles (1 fades to 0)

    private int round;                // which round we're on (1 to 5)
    private int roundsDone;           // counter: rounds finished
    private double roundTime;         // total seconds this round
    private double roundTimer;        // seconds left this round
    private int targetP1, targetP2;   // each player's target color (0-3)
    private int lastTileP1, lastTileP2; // last tile each robot was on (-1 = off the grid)
    private int lastWarningSecond;    // so each countdown beep plays only once

    public ColorGridRoom() {
        super(90); // 90 second room timer (more than enough for 5 rounds)
    }

    @Override
    public String getTitle() {
        return "Room 1: The Glitching Grid";
    }

    @Override
    public String[] getInstructions() {
        return new String[] {
            "Survive 5 ROUNDS on the glitching floor!",
            "Each round, the banner on YOUR screen shows your color: \"GO TO: YELLOW\".",
            "Both robots must be standing on their color before the timer hits 0.",
            "Round 1 gives you 10 seconds. Every round gets 1 second shorter.",
            "Miss your color = start the room over. Partner's color = -1 second.",
            "Gravity flips in rounds 3 and 5: your screen turns upside down!"
        };
    }

    // ===================== SETUP =====================

    @Override
    protected void setupRoom() {
        round = 0;
        roundsDone = 0;
        p1.setStart(100, 250);
        p2.setStart(100, 380);
        startNextRound();
    }

    /** Starts the next round: new colors, a new grid, and a shorter timer. */
    private void startNextRound() {
        round++;
        roundTime = FIRST_ROUND_TIME - TIME_DROP * (round - 1);
        roundTimer = roundTime;
        lastWarningSecond = -1;
        tileFlash = new double[ROWS][COLS];

        // two different target colors
        targetP1 = (int) (Math.random() * NUM_COLORS);
        targetP2 = (int) (Math.random() * NUM_COLORS);
        while (targetP2 == targetP1) {
            targetP2 = (int) (Math.random() * NUM_COLORS);
        }

        scramble();
        // don't let a robot start the round already standing on its target
        clearTileUnder(p1, targetP1);
        clearTileUnder(p2, targetP2);
        lastTileP1 = tileUnder(p1);
        lastTileP2 = tileUnder(p2);

        // gravity flips at the start of rounds 3 and 5
        if (round == 3 || round == 5) {
            flipGravity();
        }

        if (round > 1) {
            Sound.play(Sound.SELECT);
            flash(Color.WHITE);
            showMessage("ROUND " + round + " of " + TOTAL_ROUNDS + "! New colors - check your banner!");
        }
    }

    /** Gives every tile a random color (nested loops over rows and columns). */
    private void scramble() {
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                grid[r][c] = (int) (Math.random() * NUM_COLORS);
            }
        }
    }

    /** If the robot is standing on its target color, recolor that tile to a different color. */
    private void clearTileUnder(Robot r, int target) {
        int tile = tileUnder(r);
        if (tile == -1) {
            return;
        }
        int row = tile / COLS;
        int col = tile % COLS;
        while (grid[row][col] == target) {
            grid[row][col] = (int) (Math.random() * NUM_COLORS);
        }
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

    /** The color under the robot, or -1 if it's off the grid. */
    private int colorUnder(Robot r) {
        int tile = tileUnder(r);
        if (tile == -1) {
            return -1;
        }
        return grid[tile / COLS][tile % COLS];
    }

    // ===================== EVERY FRAME =====================

    @Override
    protected void updateRoom(Input in, double dt) {
        if (unlocked) {
            return; // door already open
        }

        // fade the glow on stepped-on tiles
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                tileFlash[r][c] = Math.max(0, tileFlash[r][c] - dt * 3);
            }
        }

        // check each robot's steps (partner's color costs 1 second)
        lastTileP1 = checkStep(p1, targetP2, lastTileP1);
        lastTileP2 = checkStep(p2, targetP1, lastTileP2);

        boolean p1Ready = colorUnder(p1) == targetP1;
        boolean p2Ready = colorUnder(p2) == targetP2;

        if (p1Ready && p2Ready) {
            finishRound();                       // both made it: next round right away
        } else {
            roundTimer -= dt;
            playCountdownBeeps();
            if (roundTimer <= 0) {
                roundTimer = 0;
                missedRound(p1Ready, p2Ready);   // time's up and someone missed
            }
        }
    }

    /** Called when a robot moves onto a new tile. Returns the tile it's on now. */
    private int checkStep(Robot me, int partnerTarget, int lastTile) {
        int tile = tileUnder(me);
        if (tile == -1 || tile == lastTile) {
            return tile; // off the grid, or still on the same tile
        }
        int row = tile / COLS;
        int col = tile % COLS;
        tileFlash[row][col] = 1;

        if (grid[row][col] == partnerTarget) {
            roundTimer -= 1; // stepping on your partner's color costs 1 second
            Sound.play(Sound.BUZZ);
            shake(4);
            popup("-1s", col * TILE + TILE / 2.0, TOP + row * TILE + TILE / 2.0, new Color(255, 80, 80));
        }
        return tile;
    }

    /** Beeps on 3, 2, 1. */
    private void playCountdownBeeps() {
        int secondsLeft = (int) Math.ceil(roundTimer);
        if (secondsLeft <= 3 && secondsLeft > 0 && secondsLeft != lastWarningSecond) {
            Sound.play(Sound.BEEP);
            lastWarningSecond = secondsLeft;
        }
    }

    /** Both robots are on their colors: count the round, then start the next one or unlock. */
    private void finishRound() {
        roundsDone++;
        Sound.play(Sound.RISING_BLIPS[roundsDone * 2]);
        burst(p1.getCenterX(), 10, p1.getCenterY(), Robot.MODEL_COLORS[targetP1], 15, 100);
        burst(p2.getCenterX(), 10, p2.getCenterY(), Robot.MODEL_COLORS[targetP2], 15, 100);

        if (roundsDone == TOTAL_ROUNDS) {
            if (p1.isFlipped()) {     // put gravity back to normal for the walk to the door
                p1.toggleFlipped();
                p2.toggleFlipped();
            }
            unlock();
        } else {
            startNextRound();
        }
    }

    /** Time ran out: says who missed, then the room fails (and restarts). */
    private void missedRound(boolean p1Ready, boolean p2Ready) {
        String who;
        if (!p1Ready && !p2Ready) {
            who = "Neither robot";
        } else if (!p1Ready) {
            who = p1.getName();
        } else {
            who = p2.getName();
        }
        fail(who + " didn't reach their color in round " + round + "!");
    }

    /** Flips gravity for BOTH robots (their screens turn upside down). */
    private void flipGravity() {
        p1.toggleFlipped();
        p2.toggleFlipped();
        Sound.play(Sound.FLIP);
        shake(8);
        flash(Color.MAGENTA);
        if (p1.isFlipped()) {
            showMessage("GRAVITY FLIP! Your screen is upside down!");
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
                    tileColor = blend(tileColor, Color.WHITE, tileFlash[r][c] * 0.7);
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
     * "GO TO: YELLOW", the seconds left, and a shrinking bar. Shows "ON IT!" once you're there.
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
        boolean onIt = colorUnder(viewer) == myTarget;
        Color c = Robot.MODEL_COLORS[myTarget];
        int x = left + 100, y = TOP + 8, w = 280, h = 62;

        g.setColor(new Color(0, 0, 0, 205));
        g.fillRoundRect(x, y, w, h, 14, 14);
        g.setStroke(new BasicStroke(4));
        g.setColor(c);
        g.drawRoundRect(x, y, w, h, 14, 14);
        g.setStroke(new BasicStroke(1));

        // color swatch + "GO TO: YELLOW"
        g.fillRoundRect(x + 12, y + 12, 38, 38, 8, 8);
        g.setFont(new Font("Monospaced", Font.BOLD, 12));
        g.setColor(Color.WHITE);
        g.drawString("ROUND " + round + "/" + TOTAL_ROUNDS + "  GO TO:", x + 60, y + 22);
        g.setFont(new Font("Monospaced", Font.BOLD, 24));
        g.setColor(c);
        g.drawString(COLOR_NAMES[myTarget], x + 60, y + 48);

        // seconds left (or "ON IT!")
        if (onIt) {
            g.setColor(new Color(60, 255, 90));
            g.setFont(new Font("Monospaced", Font.BOLD, 15));
            g.drawString("ON IT!", x + 205, y + 40);
        } else {
            if (roundTimer < 3) {
                g.setColor(new Color(255, 80, 80));
            } else {
                g.setColor(Color.WHITE);
            }
            g.setFont(new Font("Monospaced", Font.BOLD, 26));
            g.drawString(String.format("%.1f", roundTimer), x + 200, y + 44);
        }

        // shrinking time bar
        g.setColor(new Color(60, 60, 70));
        g.fillRect(x + 12, y + h - 7, w - 24, 4);
        g.setColor(c);
        g.fillRect(x + 12, y + h - 7, (int) ((w - 24) * (roundTimer / roundTime)), 4);
    }

    /** Mixes color a toward color b by amount t (0 = all a, 1 = all b). */
    private static Color blend(Color a, Color b, double t) {
        int red = (int) (a.getRed() + (b.getRed() - a.getRed()) * t);
        int green = (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t);
        int blue = (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t);
        return new Color(red, green, blue);
    }

    /** The HUD shows "ROUNDS" with a bar that fills one fifth per round. */
    @Override
    public void drawHud(Graphics2D g, int x, int y) {
        drawBar(g, x, y, "ROUNDS " + roundsDone + "/" + TOTAL_ROUNDS, roundsDone * 100.0 / TOTAL_ROUNDS, new Color(60, 255, 90));
    }
}
