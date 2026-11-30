import java.awt.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ROOM 2 - The Lever Maze
 * A REAL maze, randomly generated every attempt (so you can't memorize it), with tall walls.
 * 4 levers marked with shapes are hidden in dead ends. The correct order is random.
 * 4 clue terminals are hidden in other dead ends. A terminal only shows its clue
 * ("Lever #2 = hexagon") on the screen of the robot standing at it - so players
 * must split up, explore, and TELL each other what they found.
 * Conveyor belts in some corridors push the robots.
 * Wrong order = all levers reset + 5 seconds lost.
 *
 * MAZE GENERATION ("recursive backtracker"):
 *  start with every wall up; walk randomly to unvisited neighbor cells, knocking down the wall
 *  between; when stuck, back up until there's a new way to go. This makes a maze where every
 *  cell is reachable. Then a few extra walls are knocked down to create loops.
 */
public class LeverMazeRoom extends Room {
    private static final int COLS = 12, ROWS = 7;
    private static final int CW = 80, CH = 82;      // cell width / height in pixels
    private static final int WALL = 12;             // wall thickness
    private static final int[] SHAPES = {3, 4, 5, 6}; // triangle, square, pentagon, hexagon
    private static final int START_ROW = 3, EXIT_ROW = 3;

    private boolean[][] eastWall, southWall;        // eastWall[c][r] = wall between (c,r) and (c+1,r)
    private final List<Rectangle> walls = new ArrayList<>();
    private final List<Rectangle> conveyors = new ArrayList<>();
    private final List<double[]> conveyorPush = new ArrayList<>(); // {pushX, pushY}
    private final Lever[] levers = new Lever[4];
    private final Rectangle[] terminals = new Rectangle[4];
    private final boolean[] terminalActive = new boolean[4];
    private final boolean[][] terminalNear = new boolean[4][2]; // which robot is at which terminal
    private final int[] order = new int[4];
    private int leversDone;
    private double animTime;

    public LeverMazeRoom() {
        super(120);
        // door at the end of the exit corridor
        door.setBounds(905, TOP + EXIT_ROW * CH + 10, 45, CH - 20);
    }

    @Override
    public String getTitle() { return "Room 2: The Lever Maze"; }

    /** Dark, foggy maze: you can only see a few corridors ahead. */
    @Override
    protected double fogDistance() { return 520; }

    @Override
    public String[] getInstructions() {
        return new String[] {
            "A brand-new random maze every attempt. You can't see over the walls!",
            "4 levers are hidden in dead ends, each marked with a SHAPE.",
            "4 CLUE TERMINALS are hidden too. Only the robot standing at one can read it.",
            "Each clue tells one step, like \"Lever #2 = hexagon\". TALK to each other!",
            "Pull a lever: Player 1 presses E, Player 2 presses ENTER.",
            "Wrong order = levers reset, -5 s. Conveyor belts push you! 120 seconds."
        };
    }

    // ===================================== MAZE BUILDING =====================================

    @Override
    protected void setupRoom() {
        List<int[]> deadEnds;
        do {                          // keep generating until the maze has enough dead ends
            generateMaze();
            deadEnds = findDeadEnds();
        } while (deadEnds.size() < 8);

        // pick 8 dead ends spread far apart: 4 for levers, 4 for terminals
        List<int[]> spots = pickSpread(deadEnds, 8);
        Collections.shuffle(spots, rand);
        boolean[][] used = new boolean[COLS][ROWS];
        for (int i = 0; i < 4; i++) {
            int[] L = spots.get(i), T = spots.get(i + 4);
            levers[i] = new Lever(cellCX(L[0]) - 20, cellCY(L[1]) - 20);
            terminals[i] = new Rectangle(cellCX(T[0]) - 15, cellCY(T[1]) - 15, 30, 30);
            used[L[0]][L[1]] = true;
            used[T[0]][T[1]] = true;
        }

        addLoops(used, 14);
        addConveyors(used, 5);
        buildWallRectangles();

        // random lever order + random shapes on levers
        List<Integer> list = new ArrayList<>();
        for (int sh : SHAPES) list.add(sh);
        Collections.shuffle(list, rand);
        for (int i = 0; i < 4; i++) order[i] = list.get(i);
        Collections.shuffle(list, rand);
        for (int i = 0; i < 4; i++) levers[i].setSides(list.get(i));

        for (int i = 0; i < 4; i++) { terminalActive[i] = false; terminalNear[i][0] = false; terminalNear[i][1] = false; }
        leversDone = 0;
        p1.setStart(100, cellY(START_ROW) + 14);
        p2.setStart(100, cellY(START_ROW + 1) + 14);
    }

    private int cellX(int c)  { return c * CW; }
    private int cellY(int r)  { return TOP + r * CH; }
    private int cellCX(int c) { return c * CW + CW / 2; }
    private int cellCY(int r) { return TOP + r * CH + CH / 2; }

    private void generateMaze() {
        eastWall = new boolean[COLS][ROWS];
        southWall = new boolean[COLS][ROWS];
        for (int c = 0; c < COLS; c++)
            for (int r = 0; r < ROWS; r++) { eastWall[c][r] = true; southWall[c][r] = true; }

        // recursive backtracker (using a stack instead of recursion)
        boolean[][] visited = new boolean[COLS][ROWS];
        visited[COLS - 1][EXIT_ROW] = true; // the exit cell is kept out of the maze: it's only entered from the left
        ArrayDeque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[] {0, START_ROW});
        visited[0][START_ROW] = true;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!stack.isEmpty()) {
            int[] cur = stack.peek();
            List<int[]> options = new ArrayList<>();
            for (int[] d : dirs) {
                int nc = cur[0] + d[0], nr = cur[1] + d[1];
                if (nc >= 0 && nc < COLS && nr >= 0 && nr < ROWS && !visited[nc][nr]) options.add(new int[] {nc, nr});
            }
            if (options.isEmpty()) { stack.pop(); continue; }
            int[] next = options.get(rand.nextInt(options.size()));
            setWall(cur[0], cur[1], next[0], next[1], false);
            visited[next[0]][next[1]] = true;
            stack.push(next);
        }

        // open up a small start room (2x2) and the exit corridor
        setWall(0, START_ROW, 1, START_ROW, false);
        setWall(0, START_ROW + 1, 1, START_ROW + 1, false);
        setWall(0, START_ROW, 0, START_ROW + 1, false);
        setWall(1, START_ROW, 1, START_ROW + 1, false);
        setWall(COLS - 2, EXIT_ROW, COLS - 1, EXIT_ROW, false);
    }

    /** Sets the wall between two neighboring cells. */
    private void setWall(int c1, int r1, int c2, int r2, boolean up) {
        if (r1 == r2) eastWall[Math.min(c1, c2)][r1] = up;
        else southWall[c1][Math.min(r1, r2)] = up;
    }

    private boolean open(int c, int r, int dc, int dr) {
        int nc = c + dc, nr = r + dr;
        if (nc < 0 || nc >= COLS || nr < 0 || nr >= ROWS) return false;
        if (dr == 0) return !eastWall[Math.min(c, nc)][r];
        return !southWall[c][Math.min(r, nr)];
    }

    private int openings(int c, int r) {
        return (open(c, r, 1, 0) ? 1 : 0) + (open(c, r, -1, 0) ? 1 : 0) + (open(c, r, 0, 1) ? 1 : 0) + (open(c, r, 0, -1) ? 1 : 0);
    }

    private boolean isSpecial(int c, int r) {
        boolean startRoom = c <= 1 && (r == START_ROW || r == START_ROW + 1);
        boolean exit = c >= COLS - 2 && r == EXIT_ROW;
        return startRoom || exit;
    }

    private boolean isExitCell(int c, int r) { return c == COLS - 1 && r == EXIT_ROW; }

    private List<int[]> findDeadEnds() {
        List<int[]> list = new ArrayList<>();
        for (int c = 0; c < COLS; c++)
            for (int r = 0; r < ROWS; r++)
                if (openings(c, r) == 1 && !isSpecial(c, r)) list.add(new int[] {c, r});
        return list;
    }

    /** Picks 'count' cells, each time choosing the one farthest from the ones already picked. */
    private List<int[]> pickSpread(List<int[]> cells, int count) {
        List<int[]> picked = new ArrayList<>();
        List<int[]> pool = new ArrayList<>(cells);
        Collections.shuffle(pool, rand);
        picked.add(pool.remove(0));
        while (picked.size() < count) {
            int best = 0;
            double bestDist = -1;
            for (int i = 0; i < pool.size(); i++) {
                double nearest = Double.MAX_VALUE;
                for (int[] p : picked) nearest = Math.min(nearest, Math.abs(p[0] - pool.get(i)[0]) + Math.abs(p[1] - pool.get(i)[1]));
                if (nearest > bestDist) { bestDist = nearest; best = i; }
            }
            picked.add(pool.remove(best));
        }
        return picked;
    }

    /** Knock down some extra walls so the maze has loops (but never next to a lever/terminal). */
    private void addLoops(boolean[][] used, int count) {
        int tries = 0;
        while (count > 0 && tries++ < 500) {
            int c = rand.nextInt(COLS), r = rand.nextInt(ROWS);
            boolean horizontal = rand.nextBoolean();
            int nc = horizontal ? c + 1 : c, nr = horizontal ? r : r + 1;
            if (nc >= COLS || nr >= ROWS || used[c][r] || used[nc][nr]) continue;
            if (isExitCell(c, r) || isExitCell(nc, nr)) continue; // keep the exit a dead end
            if (horizontal ? !eastWall[c][r] : !southWall[c][r]) continue;
            setWall(c, r, nc, nr, false);
            count--;
        }
    }

    /** Put conveyor belts on straight corridor cells, pushing along the corridor. */
    private void addConveyors(boolean[][] used, int count) {
        conveyors.clear();
        conveyorPush.clear();
        int tries = 0;
        while (conveyors.size() < count && tries++ < 500) {
            int c = rand.nextInt(COLS), r = rand.nextInt(ROWS);
            if (used[c][r] || isSpecial(c, r) || openings(c, r) != 2) continue;
            boolean vertical = open(c, r, 0, 1) && open(c, r, 0, -1);
            boolean horizontal = open(c, r, 1, 0) && open(c, r, -1, 0);
            if (!vertical && !horizontal) continue;
            double push = (rand.nextBoolean() ? 1 : -1) * 120;
            conveyors.add(new Rectangle(cellX(c) + WALL / 2, cellY(r) + WALL / 2, CW - WALL, CH - WALL));
            conveyorPush.add(vertical ? new double[] {0, push} : new double[] {push, 0});
            used[c][r] = true;
        }
    }

    private void buildWallRectangles() {
        walls.clear();
        int h = WALL / 2;
        for (int c = 0; c < COLS; c++) {
            for (int r = 0; r < ROWS; r++) {
                if (c < COLS - 1 && eastWall[c][r]) walls.add(new Rectangle(cellX(c + 1) - h, cellY(r) - h, WALL, CH + WALL));
                if (r < ROWS - 1 && southWall[c][r]) walls.add(new Rectangle(cellX(c) - h, cellY(r + 1) - h, CW + WALL, WALL));
            }
        }
        walls.add(new Rectangle(0, cellY(ROWS) - h, WIDTH, HEIGHT - cellY(ROWS) + h)); // bottom edge
    }

    // ===================================== GAMEPLAY =====================================

    @Override
    public boolean isBlocked(Rectangle r) {
        for (Rectangle w : walls) if (w.intersects(r)) return true;
        for (Rectangle t : terminals) if (t != null && t.intersects(r)) return true;
        for (Lever l : levers) if (l != null && l.getBase().intersects(r)) return true;
        return false;
    }

    private boolean nearTerminal(Robot r, Rectangle t) {
        Rectangle reach = new Rectangle(t.x - 24, t.y - 24, t.width + 48, t.height + 48);
        return reach.intersects(r.getBounds());
    }

    @Override
    protected void updateRoom(Input in, double dt) {
        animTime += dt;

        for (int i = 0; i < conveyors.size(); i++) {
            Rectangle belt = conveyors.get(i);
            double[] push = conveyorPush.get(i);
            if (belt.intersects(p1.getBounds())) p1.move(push[0] * dt, push[1] * dt, this);
            if (belt.intersects(p2.getBounds())) p2.move(push[0] * dt, push[1] * dt, this);
        }

        for (int i = 0; i < terminals.length; i++) {
            terminalNear[i][0] = nearTerminal(p1, terminals[i]);
            terminalNear[i][1] = nearTerminal(p2, terminals[i]);
            boolean active = terminalNear[i][0] || terminalNear[i][1];
            if (active && !terminalActive[i]) Sound.play(Sound.BEEP);
            terminalActive[i] = active;
        }

        if (unlocked) return;
        tryPull(p1, in);
        tryPull(p2, in);
    }

    private void tryPull(Robot r, Input in) {
        if (!in.wasPressed(r.getActionKey())) return;
        for (Lever lever : levers) {
            if (lever.isPulled() || !lever.canReach(r)) continue;
            Rectangle a = lever.getArea();

            if (lever.getSides() == order[leversDone]) {
                lever.setPulled(true);
                leversDone++;
                Sound.play(Sound.CLUNK);
                burst(a.getCenterX(), 30, a.getCenterY(), new Color(60, 255, 90), 14, 110);
                popup(leversDone + "/4", a.getCenterX(), a.getCenterY(), new Color(120, 255, 140));
                shake(3);
                showMessage("Lever " + leversDone + " of 4 pulled!");
                if (leversDone == levers.length) unlock();
            } else {
                for (Lever l : levers) l.setPulled(false);
                leversDone = 0;
                timeLeft -= 5;
                Sound.play(Sound.ALARM);
                burst(a.getCenterX(), 30, a.getCenterY(), new Color(255, 60, 60), 18, 140);
                popup("-5s", a.getCenterX(), a.getCenterY(), new Color(255, 80, 80));
                shake(9);
                flash(new Color(255, 40, 40));
                showMessage("WRONG ORDER! All levers reset. -5 seconds");
            }
            return;
        }
    }

    // ===================================== DRAWING =====================================

    @Override
    protected void addFloor(Scene s) {
        for (int c = 0; c < COLS; c++)
            for (int r = 0; r < ROWS; r++)
                s.addFloorRect(cellX(c), cellY(r), CW, CH, 0, (c + r) % 2 == 0 ? new Color(52, 55, 64) : new Color(45, 47, 55));

        for (int i = 0; i < conveyors.size(); i++) {
            Rectangle b = conveyors.get(i);
            double[] push = conveyorPush.get(i);
            boolean vertical = push[0] == 0;
            double dir = Math.signum(vertical ? push[1] : push[0]);
            s.addFloorRect(b.x, b.y, b.width, b.height, 0.5, new Color(60, 60, 72));
            double offset = ((animTime * 60 * dir) % 24 + 24) % 24;
            int len = vertical ? b.height : b.width;
            for (double t = -24 + offset; t < len; t += 24) {
                double from = Math.max(t, 0), to = Math.min(t + 8, len);
                if (to <= from) continue;
                if (vertical) s.addFloorRect(b.x, b.y + from, b.width, to - from, 1, new Color(230, 150, 40));
                else          s.addFloorRect(b.x + from, b.y, to - from, b.height, 1, new Color(230, 150, 40));
            }
        }

        for (int i = 0; i < terminals.length; i++) {
            Rectangle t = terminals[i];
            Color pad = terminalActive[i] ? new Color(60, 200, 255, 110) : new Color(60, 200, 255, 35);
            s.addFloorRect(t.x - 20, t.y - 20, t.width + 40, t.height + 40, 0.8, pad);
        }
    }

    @Override
    protected void addObjects(Scene s) {
        Color wallColor = new Color(120, 125, 142);
        for (Rectangle w : walls) s.addBox(w.x, w.y, w.width, w.height, 0, WALL_HEIGHT, wallColor);
        for (Lever l : levers) l.addToScene(s);
        for (int i = 0; i < terminals.length; i++) {
            Rectangle t = terminals[i];
            s.addBox(t.x, t.y, t.width, t.height, 0, 34, new Color(70, 75, 90));
            Color screen = terminalActive[i] ? new Color(80, 220, 255) : new Color(30, 70, 90);
            s.addBox(t.x + 4, t.y + 4, t.width - 8, t.height - 8, 34, 4, screen, true);
        }
    }

    @Override
    protected void drawOverlay(Graphics2D g, Scene s, Robot viewer) {
        int me = (viewer == p1) ? 0 : 1;

        // lever shapes: only if you can actually see the lever (no peeking through walls)
        for (Lever l : levers) {
            Rectangle a = l.getArea();
            if (Math.hypot(a.getCenterX() - viewer.getCenterX(), a.getCenterY() - viewer.getCenterY()) < 320
                    && canSee(viewer, a.getCenterX(), a.getCenterY())) {
                l.drawClue(g, s);
            }
        }

        // terminals: ONLY the robot standing at a terminal sees its clue
        for (int i = 0; i < terminals.length; i++) {
            Rectangle t = terminals[i];
            double[] p = s.project(t.getCenterX(), 60, t.getCenterY());
            if (!Scene.isInFront(p)) continue;
            int x = (int) p[0], y = (int) p[1];
            if (terminalNear[i][me]) {
                g.setColor(new Color(10, 30, 40, 235));
                g.fillRoundRect(x - 66, y - 38, 132, 44, 10, 10);
                g.setColor(new Color(80, 220, 255));
                g.drawRoundRect(x - 66, y - 38, 132, 44, 10, 10);
                g.setFont(new Font("Monospaced", Font.BOLD, 15));
                g.drawString("LEVER #" + (i + 1) + " =", x - 58, y - 10);
                Lever.drawShape(g, x + 42, y - 16, 13, order[i]);
            } else if (canSee(viewer, t.getCenterX(), t.getCenterY())
                       && Math.hypot(t.getCenterX() - viewer.getCenterX(), t.getCenterY() - viewer.getCenterY()) < 320) {
                g.setColor(new Color(80, 220, 255, 190));
                g.setFont(new Font("Monospaced", Font.BOLD, 20));
                g.drawString("?", x - 6, y);
            }
        }
    }

    @Override
    public void drawHud(Graphics2D g, int x, int y) {
        drawBar(g, x, y, "LEVERS", leversDone * 100.0 / levers.length, new Color(255, 200, 60));
    }
}
