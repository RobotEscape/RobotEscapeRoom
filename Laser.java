import java.awt.*;

/**
 * A security laser. Two kinds:
 *  - BLINKING: a vertical beam that turns on and off on a timer
 *  - SWEEPING: a horizontal beam that slides up and down between two emitters
 */
public class Laser {
    private final boolean blinking;
    private double time;

    // blinking laser settings
    private int beamX;
    private double onTime, offTime, phase;

    // sweeping laser settings
    private int x1, x2;
    private double beamY, speed;

    private Laser(boolean blinking) { this.blinking = blinking; }

    public static Laser blinking(int x, double onTime, double offTime, double phase) {
        Laser l = new Laser(true);
        l.beamX = x;
        l.onTime = onTime;
        l.offTime = offTime;
        l.phase = phase;
        return l;
    }

    public static Laser sweeping(int x1, int x2, double startY, double speed) {
        Laser l = new Laser(false);
        l.x1 = x1;
        l.x2 = x2;
        l.beamY = startY;
        l.speed = speed;
        return l;
    }

    public void update(double dt) {
        time += dt;
        if (!blinking) {
            beamY += speed * dt;
            if (beamY < Room.TOP + 5)      { beamY = Room.TOP + 5;      speed = -speed; }
            if (beamY > Room.HEIGHT - 5)   { beamY = Room.HEIGHT - 5;   speed = -speed; }
        }
    }

    private double cyclePos() {
        return (time + phase) % (onTime + offTime);
    }

    public boolean isActive() {
        return !blinking || cyclePos() < onTime;
    }

    /** About to turn on - drawn as a flickering warning so players can react. */
    private boolean isWarning() {
        return blinking && !isActive() && (onTime + offTime - cyclePos()) < 0.4;
    }

    public Rectangle getBeam() {
        if (blinking) return new Rectangle(beamX - 3, Room.TOP, 6, Room.HEIGHT - Room.TOP);
        return new Rectangle(x1, (int) beamY - 3, x2 - x1, 6);
    }

    public boolean hits(Robot r) {
        return isActive() && getBeam().intersects(r.getBounds());
    }

    /**
     * 3D model: metal emitter posts with a glowing red beam between them.
     * The beam floats at robot-body height so you can see robots touching it.
     */
    public void addToScene(Scene s) {
        Color post = new Color(140, 140, 155);
        Color beam = new Color(255, 40, 40);
        Color glow = new Color(255, 60, 60, 70);
        final double BEAM_Y = 14, BEAM_H = 5;

        if (blinking) {
            s.addBox(beamX - 6, Room.TOP, 12, 10, 0, 34, post);
            s.addBox(beamX - 6, Room.HEIGHT - 10, 12, 10, 0, 34, post);
            double len = Room.HEIGHT - Room.TOP - 20;
            if (isActive()) {
                s.addBox(beamX - 2, Room.TOP + 10, 4, len, BEAM_Y, BEAM_H, beam, true);
                s.addBox(beamX - 5, Room.TOP + 10, 10, len, BEAM_Y - 3, BEAM_H + 6, glow, true);
            } else if (isWarning() && ((int) (time * 12)) % 2 == 0) {
                s.addBox(beamX - 1, Room.TOP + 10, 2, len, BEAM_Y + 1, 2, new Color(255, 90, 90, 140), true);
            }
        } else {
            double z = beamY;
            s.addBox(x1 - 12, z - 6, 12, 12, 0, 34, post);
            s.addBox(x2, z - 6, 12, 12, 0, 34, post);
            s.addBox(x1, z - 2, x2 - x1, 4, BEAM_Y, BEAM_H, beam, true);
            s.addBox(x1, z - 5, x2 - x1, 10, BEAM_Y - 3, BEAM_H + 6, glow, true);
        }
    }
}
