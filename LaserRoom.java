import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * ROOM 3 - Laser Security Hall
 * Dodge the lasers to reach the safe zone. Getting hit sends that robot back to the start
 * and raises the shared SUSPICION meter. At 100% suspicion, security catches you.
 * Both robots must reach the safe zone to unlock the door.
 */
public class LaserRoom extends Room {
    private static final int SAFE_X = 800;
    private final List<Laser> lasers = new ArrayList<>();
    private double suspicion;
    private final boolean[] waitingToRespawn = new boolean[2]; // robot got hit and is stunned

    public LaserRoom() {
        super(75);
    }

    @Override
    public String getTitle() { return "Room 3: Laser Security Hall"; }

    @Override
    public String[] getInstructions() {
        return new String[] {
            "Security lasers guard the final hallway.",
            "Blinking lasers flicker right before they turn on - time your run!",
            "Sweeping lasers slide up and down - slip past them.",
            "Get hit = back to the start AND the suspicion meter goes up.",
            "Suspicion hits 100% = security catches you.",
            "BOTH robots must reach the SAFE ZONE to unlock the door. 75 seconds."
        };
    }

    @Override
    protected void setupRoom() {
        suspicion = 0;
        waitingToRespawn[0] = false;
        waitingToRespawn[1] = false;
        lasers.clear();
        lasers.add(Laser.blinking(170, 1.2, 1.0, 0.0));
        lasers.add(Laser.sweeping(230, 380, TOP + 10, 170));
        lasers.add(Laser.blinking(440, 1.0, 1.0, 0.5));
        lasers.add(Laser.blinking(500, 1.0, 1.0, 1.4));
        lasers.add(Laser.sweeping(560, 760, TOP + 10, 200));
        lasers.add(Laser.sweeping(560, 760, HEIGHT - 10, -200));
        p1.setStart(100, TOP + 220);
        p2.setStart(100, TOP + 320);
    }

    @Override
    protected void updateRoom(Input in, double dt) {
        for (Laser l : lasers) l.update(dt);

        // a hit robot shakes for a moment, then teleports back to the start
        respawnIfReady(p1, 0);
        respawnIfReady(p2, 1);
        if (unlocked) return;

        checkHit(p1, 0);
        checkHit(p2, 1);
        if (suspicion >= 100) {
            suspicion = 100;
            fail("Security caught you! Suspicion hit 100%.");
            return;
        }

        if (p1.getX() >= SAFE_X && p2.getX() >= SAFE_X) unlock();
    }

    private void checkHit(Robot r, int index) {
        if (r.isStunned() || waitingToRespawn[index]) return;
        for (Laser l : lasers) {
            if (l.hits(r)) {
                suspicion += 25;
                r.stun(0.6);
                waitingToRespawn[index] = true;
                Sound.play(Sound.ZAP);
                burst(r.getCenterX(), 25, r.getCenterY(), new Color(255, 220, 80), 25, 180);
                popup("+25% SUSPICION", r.getCenterX(), r.getCenterY(), new Color(255, 90, 90));
                shake(10);
                flash(new Color(255, 30, 30));
                showMessage(r.getName() + " was spotted!");
                if (suspicion >= 50 && suspicion < 100) Sound.play(Sound.ALARM);
                return;
            }
        }
    }

    private void respawnIfReady(Robot r, int index) {
        if (waitingToRespawn[index] && !r.isStunned()) {
            waitingToRespawn[index] = false;
            r.backToStart();
            Sound.play(Sound.TELEPORT);
            burst(r.getCenterX(), 10, r.getCenterY(), new Color(80, 220, 255), 20, 120);
        }
    }

    @Override
    protected void addFloor(Scene s) {
        // striped metal floor in the danger zone
        for (int x = 0; x < SAFE_X; x += 40) {
            s.addFloorRect(x, TOP, 40, HEIGHT - TOP, 0, (x / 40) % 2 == 0 ? new Color(50, 52, 62) : new Color(43, 45, 54));
        }
        // safe zone
        s.addFloorRect(SAFE_X, TOP, WIDTH - SAFE_X, HEIGHT - TOP, 0, new Color(40, 95, 58));
        s.addFloorRect(SAFE_X, TOP, 6, HEIGHT - TOP, 0.5, new Color(90, 230, 120));
    }

    @Override
    protected void addObjects(Scene s) {
        for (Laser l : lasers) l.addToScene(s);
    }

    @Override
    protected void drawOverlay(Graphics2D g, Scene s, Robot viewer) {
        double[] p = s.project(SAFE_X + 80, 0, TOP + 60);
        if (!Scene.isInFront(p)) return;
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        g.setColor(new Color(110, 240, 140));
        String txt = "SAFE ZONE";
        g.drawString(txt, (int) p[0] - g.getFontMetrics().stringWidth(txt) / 2, (int) p[1]);
    }

    @Override
    public void drawHud(Graphics2D g, int x, int y) {
        drawBar(g, x, y, "SUSPICION", suspicion, new Color(255, 60, 60));
    }
}
