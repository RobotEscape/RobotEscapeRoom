import java.awt.*;
import java.util.Random;

/**
 * One player's robot: movement, collision, animation, and its 3D model.
 *
 * CONTROLS (like Roblox / tank controls, because the camera is behind you):
 *  - Forward / back keys drive the robot the way it's facing.
 *  - Left / right keys TURN the robot.
 *
 * MOVEMENT FEEL ("natural but robotic"):
 *  - Speeds up and slows down smoothly (acceleration + braking) instead of starting/stopping instantly.
 *  - Turning speeds up and slows down too, like a servo motor spinning up.
 *  - Legs step, arms swing, body bounces while walking.
 *  - When standing still, the head "scans" left and right in small servo moves, and the eyes blink.
 *  - The antenna is on a spring, so it wobbles when the robot starts or stops.
 */
public class Robot {
    public static final int SIZE = 34;
    public static final double SPEED = 175;        // top speed, pixels per second
    private static final double ACCEL = 900;       // how fast it speeds up
    private static final double BRAKE = 1800;      // how fast it slows down
    private static final double TURN_SPEED = 3.3;  // top turning speed (radians per second)
    private static final double TURN_ACCEL = 16;   // how fast turning speeds up / slows down

    // The 4 robot models players choose from (index = model number)
    public static final String[] MODEL_NAMES = {"Boxy", "Roundy", "Sparky", "Visor"};
    public static final Color[] MODEL_COLORS = {
        new Color(235, 75, 75),    // red
        new Color(70, 145, 245),   // blue
        new Color(80, 205, 115),   // green
        new Color(245, 205, 60)    // yellow
    };

    private double x, y;                 // top-left of the 34x34 collision box (game coordinates)
    private double vx, vy;               // current velocity
    private double heading;              // direction the robot faces (radians, 0 = toward +y)
    private double forwardSpeed;         // + = driving forward, - = reversing
    private double turnRate;             // current turning speed
    private double startHeading;

    // this robot's camera (it smoothly follows behind the robot)
    private double camYaw, camRoll;
    private double startX, startY;
    private final String name;
    private final int model;
    private final Color color;
    private final int upKey, downKey, leftKey, rightKey, actionKey;
    private boolean gravityFlipped = false;
    private double stunTimer = 0;
    private final Pose pose = new Pose();
    private final Random rand = new Random();

    public Robot(String name, int model, int up, int down, int left, int right, int action) {
        this.name = name;
        this.model = model;
        this.color = MODEL_COLORS[model];
        this.upKey = up;
        this.downKey = down;
        this.leftKey = left;
        this.rightKey = right;
        this.actionKey = action;
    }

    // ============================== MOVEMENT ==============================

    public void update(Input in, Room room, double dt) {
        // 1. read the keys
        double throttle = 0, turn = 0;
        if (stunTimer <= 0) {
            if (in.isDown(upKey))    throttle += 1;
            if (in.isDown(downKey))  throttle -= 1;
            if (in.isDown(leftKey))  turn += 1;
            if (in.isDown(rightKey)) turn -= 1;
        }

        // 2. turning: the turn speed ramps up and down like a motor
        turnRate = approach(turnRate, turn * TURN_SPEED, TURN_ACCEL * dt);
        heading += turnRate * dt;

        // 3. driving: accelerate toward top speed (reverse is slower), brake when no key is held
        double targetSpeed = throttle > 0 ? SPEED : throttle < 0 ? -SPEED * 0.55 : 0;
        forwardSpeed = approach(forwardSpeed, targetSpeed, (throttle != 0 ? ACCEL : BRAKE) * dt);
        vx = Math.sin(heading) * forwardSpeed;
        vy = Math.cos(heading) * forwardSpeed;

        // 4. move, and lose speed when pushing against a wall
        double oldX = x, oldY = y;
        move(vx * dt, vy * dt, room);
        double moved = Math.hypot(x - oldX, y - oldY), wanted = Math.abs(forwardSpeed * dt);
        if (wanted > 0 && moved < wanted * 0.3) forwardSpeed *= 0.5;

        // 5. camera smoothly swings around to stay behind the robot; rolls upside down when gravity flips
        camYaw += angleDiff(heading, camYaw) * Math.min(1, dt * 5);
        camRoll += ((gravityFlipped ? Math.PI : 0) - camRoll) * Math.min(1, dt * 4);

        animate(dt);
    }

    /** Move by (mx, my), trying X and Y separately so robots slide along walls. */
    public void move(double mx, double my, Room room) {
        x += mx;
        if (outOfBounds() || room.blocked(getBounds())) x -= mx;
        y += my;
        if (outOfBounds() || room.blocked(getBounds())) y -= my;
    }

    private boolean outOfBounds() {
        return x < 0 || y < Room.TOP || x + SIZE > Room.WIDTH || y + SIZE > Room.HEIGHT;
    }

    private static double approach(double value, double target, double maxStep) {
        if (value < target) return Math.min(value + maxStep, target);
        return Math.max(value - maxStep, target);
    }

    // ============================== ANIMATION ==============================

    /** Updates the robot's pose (legs, head, antenna...) based on how it's moving. */
    private void animate(double dt) {
        double speed = Math.hypot(vx, vy);
        double prevSpeed = pose.speed;
        pose.speed = speed;
        pose.time += dt;

        pose.yaw = heading;

        // walking cycle: legs/arms move faster the faster you go (turning in place also steps)
        double turning = Math.abs(turnRate) / TURN_SPEED;
        double walk = Math.min(1, speed / SPEED + turning * 0.5);
        pose.walkPhase += (speed + Math.abs(turnRate) * 40) * dt * 0.075 * (forwardSpeed < 0 ? -1 : 1);
        pose.walkAmount = approach(pose.walkAmount, walk, dt * 6);

        // idle head scan: every ~2 seconds pick a new direction, then turn there like a servo
        if (speed < 20 && turning < 0.1) {
            pose.idleTimer -= dt;
            if (pose.idleTimer <= 0) {
                double[] spots = {-0.7, -0.35, 0, 0, 0.35, 0.7};
                pose.headTarget = spots[rand.nextInt(spots.length)];
                pose.idleTimer = 1.2 + rand.nextDouble() * 1.5;
            }
        } else {
            pose.headTarget = 0;
            pose.idleTimer = 0.8;
        }
        pose.headYaw = approach(pose.headYaw, pose.headTarget, dt * 3.5);

        // blinking
        pose.blinkTimer -= dt;
        if (pose.blinkTimer <= 0) pose.blinkTimer = 2 + rand.nextDouble() * 3;
        pose.blinking = pose.blinkTimer < 0.12;

        // antenna spring: kicked by speeding up / slowing down, then wobbles back
        double accel = (speed - prevSpeed) / Math.max(dt, 0.001);
        pose.antennaVel += (-pose.antenna * 120 - pose.antennaVel * 8 - accel * 0.1) * dt;
        pose.antenna += pose.antennaVel * dt;

        // stun: shake in place
        if (stunTimer > 0) {
            stunTimer -= dt;
            pose.jitterX = (rand.nextDouble() - 0.5) * 6;
            pose.jitterZ = (rand.nextDouble() - 0.5) * 6;
            pose.yaw = heading + (rand.nextDouble() - 0.5) * 0.6;
        } else {
            pose.jitterX = 0;
            pose.jitterZ = 0;
        }
        pose.stunned = stunTimer > 0;
        pose.flipped = gravityFlipped;
    }

    /** Shortest angle from 'b' to 'a' (between -PI and PI). */
    private static double angleDiff(double a, double b) {
        double d = a - b;
        while (d > Math.PI) d -= 2 * Math.PI;
        while (d < -Math.PI) d += 2 * Math.PI;
        return d;
    }

    // ============================== GETTERS / SETTERS ==============================

    /** Place the robot and remember this spot as its start (for "go back to the beginning"). */
    public void setStart(double sx, double sy) {
        setStart(sx, sy, Math.PI / 2); // default: facing right (into the room)
    }

    /** Place the robot facing 'heading' and remember this as its start. */
    public void setStart(double sx, double sy, double heading) {
        startX = sx;
        startY = sy;
        startHeading = heading;
        stunTimer = 0;
        backToStart();
        camRoll = 0;
    }

    public void backToStart() {
        x = startX;
        y = startY;
        vx = 0;
        vy = 0;
        forwardSpeed = 0;
        turnRate = 0;
        heading = startHeading;
        camYaw = startHeading;   // snap the camera behind the robot
        pose.yaw = heading;
    }

    public double getHeading()   { return heading; }
    public double getCamYaw()    { return camYaw; }
    public double getCamRoll()   { return camRoll; }

    public void stun(double seconds) { stunTimer = seconds; vx = 0; vy = 0; forwardSpeed = 0; turnRate = 0; }
    public boolean isStunned()       { return stunTimer > 0; }

    public Rectangle getBounds() { return new Rectangle((int) x, (int) y, SIZE, SIZE); }
    public double getCenterX()   { return x + SIZE / 2.0; }
    public double getCenterY()   { return y + SIZE / 2.0; }
    public double getX()         { return x; }
    public String getName()      { return name; }
    public int getModel()        { return model; }
    public Color getColor()      { return color; }
    public int getActionKey()    { return actionKey; }

    /** Gravity flip: this robot's camera rolls upside down, so left and right feel reversed. */
    public boolean isFlipped()   { return gravityFlipped; }
    public void setFlipped(boolean f) { gravityFlipped = f; }
    public void toggleFlipped()  { gravityFlipped = !gravityFlipped; }

    // ============================== DRAWING ==============================

    public void addToScene(Scene s) {
        addModel(s, getCenterX(), getCenterY(), model, pose);
    }

    /** Name tag floating above the robot's head. */
    public void drawLabel(Graphics2D g, Scene s) {
        double[] p = s.project(getCenterX(), 70, getCenterY());
        if (!Scene.isInFront(p)) return;
        g.setFont(new Font("Monospaced", Font.BOLD, 13));
        FontMetrics fm = g.getFontMetrics();
        int w = fm.stringWidth(name);
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect((int) p[0] - w / 2 - 4, (int) p[1] - 13, w + 8, 17, 6, 6);
        g.setColor(pose.stunned ? new Color(255, 90, 90) : Color.WHITE);
        g.drawString(name, (int) p[0] - w / 2, (int) p[1]);
    }

    /** All the numbers that describe how the robot is posed right now. */
    public static class Pose {
        public double yaw, headYaw, headTarget, walkPhase, walkAmount, speed, time;
        public double idleTimer, blinkTimer = 2, antenna, antennaVel, jitterX, jitterZ;
        public boolean blinking, stunned, flipped;

        /** Used by the menus: a robot standing still, scanning around and blinking. */
        public void idle(double t) {
            time = t;
            // head looks at a new spot every 1.6 seconds, turning there quickly like a servo
            double[] spots = {0, -0.6, 0.2, 0.6, -0.2, 0};
            int seg = (int) Math.floor(t / 1.6);
            double from = spots[Math.floorMod(seg - 1, spots.length)], to = spots[Math.floorMod(seg, spots.length)];
            double f = Math.min(1, (t - seg * 1.6) / 0.35);
            f = f * f * (3 - 2 * f); // smooth start and stop
            headYaw = from + (to - from) * f;
            blinking = (t % 3.3) < 0.12;
        }
    }

    /**
     * Builds the robot from 3D boxes around the point (cx, cz).
     * Every part is turned by the robot's yaw so it faces where it's walking.
     * Static so the menus can show 3D robots too.
     */
    public static void addModel(Scene s, double cx, double cz, int model, Pose p) {
        Color c = MODEL_COLORS[model];
        Color dark = c.darker();
        Color head = c.brighter();
        Color metal = new Color(55, 55, 62);
        cx += p.jitterX;
        cz += p.jitterZ;

        double step = Math.sin(p.walkPhase);              // -1..1 through each step
        double amt = p.walkAmount;                        // 0 = standing, 1 = full speed
        double bob = Math.abs(step) * 2.2 * amt;          // body bounces once per step
        double yaw = p.yaw;

        // soft shadow under the robot
        double r = 19;
        s.addFloorPoly(new double[][] {{cx - r, cz}, {cx, cz - r}, {cx + r, cz}, {cx, cz + r}}, 0.6, new Color(0, 0, 0, 70));
        s.addFloorPoly(new double[][] {{cx - r * 0.7, cz - r * 0.7}, {cx + r * 0.7, cz - r * 0.7},
                                       {cx + r * 0.7, cz + r * 0.7}, {cx - r * 0.7, cz + r * 0.7}}, 0.7, new Color(0, 0, 0, 50));

        // legs: alternate lifting and swinging forward/back
        double liftL = Math.max(0, step) * 5 * amt, liftR = Math.max(0, -step) * 5 * amt;
        double swing = Math.cos(p.walkPhase) * 4 * amt;
        s.addRotBox(cx, cz, yaw, -13, -7 + swing, 9, 14, liftL, 8, metal, false);
        s.addRotBox(cx, cz, yaw, 4, -7 - swing, 9, 14, liftR, 8, metal, false);

        // body
        double bodyY = 8 + bob;
        s.addRotBox(cx, cz, yaw, -13, -11, 26, 22, bodyY, 21, c, false);
        s.addRotDecal(cx, cz, yaw, -5, bodyY + 5, 11, 10, 8, dark);          // chest panel
        Color light = (p.time % 1.0 < 0.5) ? new Color(255, 220, 80) : new Color(120, 100, 40);
        s.addRotDecal(cx, cz, yaw, 7, bodyY + 15, 11, 3, 3, light);          // blinking status light

        // arms swing opposite to legs
        s.addRotBox(cx, cz, yaw, -17, -4 - swing, 4, 8, bodyY + 5, 14, dark, false);
        s.addRotBox(cx, cz, yaw, 13, -4 + swing, 4, 8, bodyY + 5, 14, dark, false);

        // neck
        s.addRotBox(cx, cz, yaw, -3, -3, 6, 6, bodyY + 21, 3, metal, false);

        // head: turns on its own (yaw + headYaw) - shape depends on model
        double hy = bodyY + 24, hYaw = yaw + p.headYaw, headTop, faceZ;
        switch (model) {
            case 0:  s.addRotBox(cx, cz, hYaw, -9, -8, 18, 16, hy, 15, head, false);
                     headTop = hy + 15; faceZ = 8; break;
            case 1:  s.addRotBox(cx, cz, hYaw, -7, -7, 14, 14, hy, 14, head, false);
                     s.addRotBox(cx, cz, hYaw, -10, -4, 20, 8, hy + 2, 10, head, false);
                     headTop = hy + 14; faceZ = 7; break;
            case 2:  s.addRotBox(cx, cz, hYaw, -10, -9, 20, 18, hy, 10, head, false);
                     s.addRotBox(cx, cz, hYaw, -6, -6, 12, 12, hy + 10, 6, head, false);
                     headTop = hy + 16; faceZ = 9; break;
            default: s.addRotBox(cx, cz, hYaw, -12, -8, 24, 16, hy, 13, head, false);
                     headTop = hy + 13; faceZ = 8;
        }

        // eyes (red and squinting when stunned)
        double eyeH = p.blinking ? 1 : 5;
        Color eye = p.stunned ? new Color(255, 60, 60) : Color.WHITE;
        if (model == 3) {
            Color visor = p.stunned ? new Color(255, 60, 60) : new Color(40, 255, 240);
            s.addRotDecal(cx, cz, hYaw, -9, hy + 5, faceZ, 18, p.blinking ? 1 : 4, visor);
        } else {
            s.addRotDecal(cx, cz, hYaw, -6, hy + 5 + (5 - eyeH) / 2, faceZ, 4, eyeH, eye);
            s.addRotDecal(cx, cz, hYaw, 2, hy + 5 + (5 - eyeH) / 2, faceZ, 4, eyeH, eye);
        }

        // antenna on a spring + LED (green normally, magenta when gravity is flipped, flashing red when stunned)
        Color led = p.stunned ? ((p.time * 10) % 2 < 1 ? Color.RED : Color.DARK_GRAY)
                  : p.flipped ? Color.MAGENTA : new Color(60, 255, 90);
        double wob = Math.max(-5, Math.min(5, p.antenna * 6));
        if (model == 2) {
            for (double ax : new double[] {-7, 5}) {
                s.addRotBox(cx, cz, hYaw, ax, -2, 2, 2, headTop, 9, Color.LIGHT_GRAY, false);
                s.addRotBox(cx, cz, hYaw, ax - 1.5, -3.5 + wob, 5, 5, headTop + 9, 5, led, true);
            }
        } else {
            s.addRotBox(cx, cz, hYaw, -1, -1, 2, 2, headTop, 9, Color.LIGHT_GRAY, false);
            s.addRotBox(cx, cz, hYaw, -3, -3 + wob, 6, 6, headTop + 9, 6, led, true);
        }
    }
}
