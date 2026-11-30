import java.awt.*;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Base class for every escape room. Handles the things ALL rooms share:
 * the room timer, the locked/unlocked exit door, pop-up messages, failing,
 * star ratings, the camera, drawing, and "game feel" effects
 * (screen shake, flashes, sparks, floating text).
 * Each specific room (subclass) fills in setupRoom, updateRoom and addObjects.
 */
public abstract class Room {
    public static final int WIDTH = 960;
    public static final int HEIGHT = 640;
    public static final int TOP = 60; // the game area starts below the 60px HUD bar

    protected Robot p1, p2;
    protected final double timeLimit;
    protected double timeLeft;
    protected boolean unlocked;
    protected final Rectangle door = new Rectangle(905, 300, 45, 90);
    protected final Random rand = new Random();

    private boolean failed;
    private String failReason = "";
    private String message = "";
    private double messageTimer = 0;

    public static final int WALL_HEIGHT = 90; // taller than the camera, so you can't see over walls
    private static final Color FOG = new Color(16, 16, 24);

    /** How far you can see before things fade into darkness. The maze overrides this to be spookier. */
    protected double fogDistance() { return 1100; }

    // effects
    private double shake = 0;
    private double flashAlpha = 0;
    private Color flashColor = Color.RED;
    private final List<Particle> particles = new ArrayList<>();
    private final List<Popup> popups = new ArrayList<>();
    private int lastTickSecond = -1;

    public Room(double timeLimitSeconds) {
        this.timeLimit = timeLimitSeconds;
    }

    // ---------- things each room must define ----------
    public abstract String getTitle();
    public abstract String[] getInstructions();
    protected abstract void setupRoom();                       // place robots, reset puzzle
    protected abstract void updateRoom(Input in, double dt);   // puzzle logic every frame
    protected abstract void addObjects(Scene s);               // 3D walls, levers, lasers...

    /** Floor of the room. Default: dark checkerboard tiles. Rooms can override it. */
    protected void addFloor(Scene s) {
        for (int x = 0; x < WIDTH; x += 64) {
            for (int z = TOP; z < HEIGHT; z += 64) {
                boolean even = ((x + z - TOP) / 64) % 2 == 0;
                s.addFloorRect(x, z, 64, Math.min(64, HEIGHT - z), 0, even ? new Color(52, 55, 64) : new Color(44, 46, 54));
            }
        }
    }

    /** 2D things drawn on top of a player's 3D view (clue shapes, signs...). 'viewer' = whose screen it is. */
    protected void drawOverlay(Graphics2D g, Scene s, Robot viewer) { }

    /**
     * Can the viewer see this spot, or is a wall in the way?
     * Walks along the line from the robot to the spot, checking for walls.
     */
    protected boolean canSee(Robot viewer, double x, double z) {
        double sx = viewer.getCenterX(), sz = viewer.getCenterY();
        double dist = Math.hypot(x - sx, z - sz);
        int steps = (int) (dist / 6);
        int stopAt = (int) (steps * Math.max(0, dist - 30) / Math.max(dist, 1)); // ignore the target object itself
        for (int i = 1; i < stopAt; i++) {
            double t = (double) i / steps;
            if (isBlocked(new Rectangle((int) (sx + (x - sx) * t) - 1, (int) (sz + (z - sz) * t) - 1, 2, 2))) return false;
        }
        return true;
    }

    /** Rooms with walls override this. */
    public boolean isBlocked(Rectangle r) { return false; }

    /** What robots actually check: room walls, door posts, plus the door while it's locked. */
    public boolean blocked(Rectangle r) {
        Rectangle post1 = new Rectangle(door.x, door.y - 8, door.width, 8);
        Rectangle post2 = new Rectangle(door.x, door.y + door.height, door.width, 8);
        return (!unlocked && door.intersects(r)) || post1.intersects(r) || post2.intersects(r) || isBlocked(r);
    }

    /** Rooms can draw a meter (charge, suspicion...) in the HUD. */
    public void drawHud(Graphics2D g, int x, int y) { }

    // ---------- shared logic ----------
    public void reset(Robot a, Robot b) {
        p1 = a;
        p2 = b;
        timeLeft = timeLimit;
        unlocked = false;
        failed = false;
        message = "";
        messageTimer = 0;
        shake = 0;
        flashAlpha = 0;
        particles.clear();
        popups.clear();
        lastTickSecond = -1;
        p1.setFlipped(false);
        p2.setFlipped(false);
        setupRoom();
    }

    public void update(Input in, double dt) {
        if (!unlocked) {               // room timer stops once the door is open
            timeLeft -= dt;
            int sec = (int) Math.ceil(timeLeft);
            if (sec <= 10 && sec != lastTickSecond && sec > 0) {
                Sound.play(Sound.TICK);  // ticking for the last 10 seconds
                lastTickSecond = sec;
            }
            if (timeLeft <= 0) {
                timeLeft = 0;
                fail("Time ran out!");
                return;
            }
        }
        p1.update(in, this, dt);
        p2.update(in, this, dt);
        updateRoom(in, dt);
        updateEffects(dt);
        if (messageTimer > 0) messageTimer -= dt;
    }

    private void updateEffects(double dt) {
        shake = Math.max(0, shake - dt * 30);
        flashAlpha = Math.max(0, flashAlpha - dt * 2.5);

        Iterator<Particle> it = particles.iterator();
        while (it.hasNext()) {
            Particle p = it.next();
            p.vy -= 380 * dt; // gravity
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.z += p.vz * dt;
            if (p.y < 0) { p.y = 0; p.vy *= -0.4; p.vx *= 0.6; p.vz *= 0.6; } // bounce on the floor
            p.life -= dt;
            if (p.life <= 0) it.remove();
        }
        Iterator<Popup> pit = popups.iterator();
        while (pit.hasNext()) {
            Popup p = pit.next();
            p.life -= dt;
            p.rise += dt * 40;
            if (p.life <= 0) pit.remove();
        }
    }

    protected void unlock() {
        unlocked = true;
        showMessage("DOOR UNLOCKED! Both robots go through the green door!");
        Sound.play(Sound.UNLOCK);
        burst(door.getCenterX(), 100, door.getCenterY(), new Color(60, 255, 90), 40, 220);
        shake(5);
        flash(new Color(60, 255, 90));
    }

    protected void fail(String reason) {
        failed = true;
        failReason = reason;
    }

    protected void showMessage(String text) {
        message = text;
        messageTimer = 2.5;
    }

    // ---------- effects that rooms can trigger ----------

    /** Shake the screen. Bigger number = stronger shake. */
    protected void shake(double amount) { shake = Math.max(shake, amount); }

    /** Flash the whole screen a color for a moment. */
    protected void flash(Color c) { flashColor = c; flashAlpha = 0.45; }

    /** Spray glowing sparks from a 3D point. */
    protected void burst(double x, double y, double z, Color c, int count, double speed) {
        for (int i = 0; i < count; i++) {
            double a = rand.nextDouble() * Math.PI * 2;
            double sp = speed * (0.3 + rand.nextDouble() * 0.7);
            particles.add(new Particle(x, y, z, Math.cos(a) * sp, 80 + rand.nextDouble() * speed, Math.sin(a) * sp,
                                       0.5 + rand.nextDouble() * 0.5, c));
        }
    }

    /** Floating text that rises from a spot and fades, like "+8". */
    protected void popup(String text, double x, double z, Color c) {
        popups.add(new Popup(text, x, z, c));
    }

    // ---------- results ----------

    /** Room is beaten when the door is open AND both robots are at it (in the doorway or right in front). */
    public boolean isComplete() {
        Rectangle exitZone = new Rectangle(door.x - 45, door.y, door.width + 45, door.height);
        return unlocked && p1.getBounds().intersects(exitZone) && p2.getBounds().intersects(exitZone);
    }

    public boolean isFailed()       { return failed; }
    public String getFailReason()   { return failReason; }
    public double getTimeLeft()     { return timeLeft; }

    /** LED star rating: based on how much of the room timer was left. */
    public int getStars() {
        double fraction = timeLeft / timeLimit;
        if (fraction > 0.5) return 3;
        if (fraction > 0.25) return 2;
        return 1;
    }

    // ---------- drawing ----------

    /**
     * SPLIT SCREEN: player 1's view on the left, player 2's on the right.
     * Each view has its own camera right behind that player's robot.
     */
    public void draw(Graphics2D g) {
        int viewW = WIDTH / 2, viewH = HEIGHT - TOP;
        double sx = (rand.nextDouble() - 0.5) * shake * 2, sy = (rand.nextDouble() - 0.5) * shake * 2;

        Robot[] players = {p1, p2};
        for (int i = 0; i < 2; i++) {
            Robot me = players[i];
            int left = i * viewW;
            Shape oldClip = g.getClip();
            g.clipRect(left, TOP, viewW, viewH);

            // darkness behind everything (same color as the fog)
            g.setColor(FOG);
            g.fillRect(left, TOP, viewW, viewH);

            Scene s = followCamera(me, left + viewW / 2.0 + sx, TOP + viewH * 0.42 + sy);
            s.setFog(fogDistance(), FOG, Math.max(viewW, viewH) / 2.0);
            addFloor(s);
            addOuterWalls(s);
            addObjects(s);
            addDoor(s);
            p1.addToScene(s);
            p2.addToScene(s);
            for (Particle p : particles) {
                double size = 3 + 3 * Math.min(1, p.life);
                s.addBox(p.x - size / 2, p.z - size / 2, size, size, p.y, size, p.color, true);
            }
            // smooth edges are expensive with this many shapes: turn them off for the 3D world only
            Object aa = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            s.render(g);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, aa);

            drawOverlay(g, s, me);
            (me == p1 ? p2 : p1).drawLabel(g, s); // your partner's name tag (shows through walls)
            drawPopups(g, s);

            // whose screen this is
            g.setFont(new Font("Monospaced", Font.BOLD, 14));
            g.setColor(new Color(0, 0, 0, 160));
            g.fillRoundRect(left + 8, TOP + 8, g.getFontMetrics().stringWidth(me.getName()) + 16, 22, 8, 8);
            g.setColor(me.getColor());
            g.drawString(me.getName(), left + 16, TOP + 24);

            g.setClip(oldClip);
        }

        // divider between the two screens
        g.setColor(new Color(255, 200, 60));
        g.fillRect(viewW - 2, TOP, 4, viewH);

        // screen flash
        if (flashAlpha > 0) {
            g.setColor(new Color(flashColor.getRed(), flashColor.getGreen(), flashColor.getBlue(), (int) (flashAlpha * 255)));
            g.fillRect(0, TOP, WIDTH, viewH);
        }

        if (messageTimer > 0) {
            g.setFont(new Font("Monospaced", Font.BOLD, 17));
            FontMetrics fm = g.getFontMetrics();
            int w = fm.stringWidth(message) + 30;
            int bx = (WIDTH - w) / 2, by = HEIGHT - 52;
            g.setColor(new Color(0, 0, 0, 210));
            g.fillRoundRect(bx, by, w, 34, 12, 12);
            g.setColor(Color.WHITE);
            g.drawString(message, bx + 15, by + 23);
        }
    }

    /**
     * Third-person camera (like Roblox): behind the robot and a bit above, looking past its head.
     * If a wall is between the robot and the camera, the camera slides closer so the wall doesn't block the view.
     */
    private Scene followCamera(Robot r, double screenX, double screenY) {
        double yaw = r.getCamYaw();
        double dirX = Math.sin(yaw), dirZ = Math.cos(yaw);
        double cx = r.getCenterX(), cz = r.getCenterY();
        double wantDist = 105, dist = 18;
        while (dist < wantDist) { // move back until we'd hit a wall
            double px = cx - dirX * (dist + 6), pz = cz - dirZ * (dist + 6);
            if (px < 4 || pz < TOP + 4 || px > WIDTH - 4 || pz > HEIGHT - 4) break;
            if (blocked(new Rectangle((int) px - 5, (int) pz - 5, 10, 10))) break;
            dist += 3;
        }
        // if there's no room behind the robot, raise the camera and look down instead (like Roblox)
        double squeezed = (wantDist - dist) / wantDist;          // 0 = normal, 1 = no room at all
        double camX = cx - dirX * dist, camZ = cz - dirZ * dist;
        double camY = Math.min(WALL_HEIGHT - 4, 62 + dist * 0.15 + squeezed * 40); // never see over walls
        double ahead = 70 + squeezed * 40;
        double lookX = cx + dirX * ahead, lookZ = cz + dirZ * ahead;
        return new Scene(camX, camY, camZ, lookX, 18, lookZ, 300, screenX, screenY, r.getCamRoll());
    }

    private void drawPopups(Graphics2D g, Scene s) {
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        for (Popup p : popups) {
            double[] pos = s.project(p.x, 60 + p.rise, p.z);
            if (!Scene.isInFront(pos)) continue;
            int alpha = (int) (255 * Math.min(1, p.life * 2));
            int w = g.getFontMetrics().stringWidth(p.text);
            g.setColor(new Color(0, 0, 0, alpha / 2));
            g.drawString(p.text, (int) pos[0] - w / 2 + 2, (int) pos[1] + 2);
            g.setColor(new Color(p.color.getRed(), p.color.getGreen(), p.color.getBlue(), alpha));
            g.drawString(p.text, (int) pos[0] - w / 2, (int) pos[1]);
        }
    }

    /** Tall factory walls on all 4 sides. */
    private void addOuterWalls(Scene s) {
        Color wall = new Color(85, 88, 100);
        s.addBox(-20, TOP - 20, WIDTH + 40, 20, 0, WALL_HEIGHT, wall);  // north
        s.addBox(-20, HEIGHT, WIDTH + 40, 20, 0, WALL_HEIGHT, wall);    // south
        s.addBox(-20, TOP, 20, HEIGHT - TOP, 0, WALL_HEIGHT, wall);     // west
        s.addBox(WIDTH, TOP, 20, HEIGHT - TOP, 0, WALL_HEIGHT, wall);   // east
        for (int x = 0; x < WIDTH; x += 40) {  // yellow hazard stripes on the north wall
            s.addFrontDecal(x, 70, TOP + 0.5, 20, 8, new Color(230, 190, 40));
        }
    }

    /** Door frame with a status light: red = locked (door blocks you), green = open. */
    private void addDoor(Scene s) {
        Color frame = new Color(120, 120, 135);
        s.addBox(door.x, door.y - 8, door.width, 8, 0, 100, frame);                 // left post
        s.addBox(door.x, door.y + door.height, door.width, 8, 0, 100, frame);       // right post
        s.addBox(door.x, door.y - 8, door.width, door.height + 16, 100, 10, frame); // top beam
        Color light = unlocked ? new Color(60, 255, 90) : new Color(255, 40, 40);
        s.addBox(door.x + 14, door.y + door.height / 2.0 - 8, 16, 16, 110, 12, light, true);
        if (unlocked) {
            s.addFloorRect(door.x, door.y, door.width, door.height, 0.5, new Color(60, 255, 90, 120));
        } else {
            s.addBox(door.x + 8, door.y, door.width - 16, door.height, 0, 100, new Color(120, 50, 50)); // closed door
        }
    }

    /** Helper for rooms: draws a labeled progress bar. */
    protected void drawBar(Graphics2D g, int x, int y, String label, double value, Color fill) {
        g.setFont(new Font("Monospaced", Font.BOLD, 13));
        g.setColor(Color.WHITE);
        g.drawString(label, x, y + 12);
        int barX = x + 110, barW = 200, barH = 14;
        g.setColor(new Color(70, 70, 80));
        g.fillRect(barX, y, barW, barH);
        g.setColor(fill);
        g.fillRect(barX, y, (int) (barW * Math.max(0, Math.min(100, value)) / 100), barH);
        g.setColor(Color.WHITE);
        g.drawRect(barX, y, barW, barH);
        g.drawString((int) value + "%", barX + barW + 8, y + 12);
    }

    // ---------- small effect classes ----------
    private static class Particle {
        double x, y, z, vx, vy, vz, life;
        Color color;
        Particle(double x, double y, double z, double vx, double vy, double vz, double life, Color c) {
            this.x = x; this.y = y; this.z = z; this.vx = vx; this.vy = vy; this.vz = vz; this.life = life; this.color = c;
        }
    }

    private static class Popup {
        String text;
        double x, z, life = 1.0, rise = 0;
        Color color;
        Popup(String text, double x, double z, Color c) { this.text = text; this.x = x; this.z = z; this.color = c; }
    }
}
