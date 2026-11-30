import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * A tiny 3D renderer written in plain Java (no libraries).
 *
 * World coordinates:  x = left/right,  y = height (up),  z = forward/back
 * The game logic is still 2D (x, y on the floor). We draw it in 3D by using
 * the game's y as the 3D z, and adding height.
 *
 * How it works:
 *  1. Everything in the world is made of flat 4-corner faces (quads).
 *  2. Each 3D corner is moved into "camera space" (how far right / up / ahead of the camera it is).
 *  3. Parts of faces BEHIND the camera are cut off (near-plane clipping) - needed because
 *     the camera follows right behind the robot and walls can pass right next to it.
 *  4. Each corner is "projected" to a 2D screen point (perspective: far = smaller).
 *  5. Faces facing away from the camera are skipped (back-face culling).
 *  6. Faces are drawn farthest-first so near things cover far things (painter's algorithm).
 *  7. Each face is shaded by how much it faces the light, so boxes look solid.
 */
public class Scene {
    /** One flat 4-corner face. */
    private static class Face {
        double[][] pts;   // 4 corners, each {x, y, z}
        Color color;
        double depth;     // distance from camera, used for sorting
        boolean outline;
    }

    // camera position and the directions it uses (right, up, forward)
    private final double camX, camY, camZ;
    private final double[] right = new double[3], up = new double[3], forward = new double[3];
    private final double focal;            // bigger = more zoomed in
    private final double screenCX, screenCY;

    private static final double[] LIGHT = normalize(new double[] {-0.35, 1.0, 0.55});

    // fog + culling (used by the gameplay cameras to stay fast)
    private double fogDist = 0;                 // 0 = no fog
    private Color fogColor = Color.BLACK;
    private double viewHalfSize = 10000;        // half the viewport size in pixels (for skipping off-screen things)

    private final List<Face> ground = new ArrayList<>(); // floor faces: drawn first, in the order added
    private final List<Face> faces = new ArrayList<>();  // everything else: sorted by depth

    public static final double NEAR = 4; // anything closer than this to the camera is cut off

    public Scene(double camX, double camY, double camZ,
                 double targetX, double targetY, double targetZ,
                 double focal, double screenCX, double screenCY) {
        this(camX, camY, camZ, targetX, targetY, targetZ, focal, screenCX, screenCY, 0);
    }

    /** 'roll' tilts the camera sideways (PI = completely upside down, used for gravity flips). */
    public Scene(double camX, double camY, double camZ,
                 double targetX, double targetY, double targetZ,
                 double focal, double screenCX, double screenCY, double roll) {
        this.camX = camX;
        this.camY = camY;
        this.camZ = camZ;
        this.focal = focal;
        this.screenCX = screenCX;
        this.screenCY = screenCY;

        // forward = direction from camera to target
        double[] f = normalize(new double[] {targetX - camX, targetY - camY, targetZ - camZ});
        // right = world-up x forward (then normalized); up = forward x right
        double[] r = normalize(cross(f, new double[] {0, 1, 0}));
        double[] u = cross(r, f);
        if (roll != 0) { // spin right/up around the forward direction
            double c = Math.cos(roll), sn = Math.sin(roll);
            double[] r2 = new double[3], u2 = new double[3];
            for (int i = 0; i < 3; i++) {
                r2[i] = r[i] * c + u[i] * sn;
                u2[i] = u[i] * c - r[i] * sn;
            }
            r = r2;
            u = u2;
        }
        System.arraycopy(f, 0, forward, 0, 3);
        System.arraycopy(r, 0, right, 0, 3);
        System.arraycopy(u, 0, up, 0, 3);
    }

    // ===================== projection =====================

    /**
     * Turns on fog: things fade into 'color' as they get farther away, and anything past 'distance'
     * isn't drawn at all. This makes far-away maze walls disappear into darkness (and keeps the game fast).
     */
    public void setFog(double distance, Color color, double viewportHalfSize) {
        fogDist = distance;
        fogColor = color;
        viewHalfSize = viewportHalfSize;
    }

    /**
     * Culling: returns true if a ball around (x, y, z) with this radius is completely
     * behind the camera, too far away (in the fog), or off the side of the screen.
     */
    private boolean culled(double x, double y, double z, double radius) {
        if (fogDist <= 0) return false;
        double[] c = toCamera(x, y, z);
        if (c[2] + radius < NEAR) return true;
        if (c[2] - radius > fogDist) return true;
        double sideways = Math.sqrt(c[0] * c[0] + c[1] * c[1]) - radius;
        return sideways > (c[2] + radius) * viewHalfSize * 1.15 / focal;
    }

    /**
     * Converts a 3D point to {screenX, screenY, depth}.
     * If depth is less than NEAR, the point is behind the camera - don't draw it (see isInFront).
     */
    public double[] project(double x, double y, double z) {
        double[] c = toCamera(x, y, z);
        double cz = Math.max(c[2], 0.01);
        return new double[] {screenCX + c[0] * focal / cz, screenCY - c[1] * focal / cz, c[2]};
    }

    /** True if a projected point is in front of the camera (safe to draw a label there). */
    public static boolean isInFront(double[] projected) {
        return projected[2] > NEAR;
    }

    /** World point -> {right, up, ahead} distances from the camera. */
    private double[] toCamera(double x, double y, double z) {
        double dx = x - camX, dy = y - camY, dz = z - camZ;
        return new double[] {
            dx * right[0] + dy * right[1] + dz * right[2],
            dx * up[0] + dy * up[1] + dz * up[2],
            dx * forward[0] + dy * forward[1] + dz * forward[2]
        };
    }

    // ===================== building the scene =====================

    /** A flat rectangle on the floor (or slightly above it), like a tile. */
    public void addFloorRect(double x, double z, double w, double d, double height, Color c) {
        if (culled(x + w / 2, height, z + d / 2, Math.hypot(w, d) / 2)) return;
        Face face = new Face();
        face.pts = new double[][] {{x, height, z}, {x + w, height, z}, {x + w, height, z + d}, {x, height, z + d}};
        face.color = fog(shade(c, new double[] {0, 1, 0}), x + w / 2, height, z + d / 2);
        ground.add(face);
    }

    /**
     * A solid box. (x, z) is the top-left corner on the floor, w x d is its footprint,
     * y0 is where it starts above the floor and h is its height.
     * Long boxes are cut into pieces so the depth sorting stays correct.
     */
    public void addBox(double x, double z, double w, double d, double y0, double h, Color c) {
        addBox(x, z, w, d, y0, h, c, false);
    }

    /** Same, but "glow" = true ignores lighting (for lasers and LEDs). */
    public void addBox(double x, double z, double w, double d, double y0, double h, Color c, boolean glow) {
        if (culled(x + w / 2, y0 + h / 2, z + d / 2, Math.sqrt(w * w + d * d + h * h) / 2)) return;
        final double MAX = 28; // small pieces keep the drawing order correct up close
        if (w > MAX * 1.5) {
            int n = (int) Math.ceil(w / MAX);
            for (int i = 0; i < n; i++) addBox(x + i * w / n, z, w / n, d, y0, h, c, glow);
            return;
        }
        if (d > MAX * 1.5) {
            int n = (int) Math.ceil(d / MAX);
            for (int i = 0; i < n; i++) addBox(x, z + i * d / n, w, d / n, y0, h, c, glow);
            return;
        }
        double x2 = x + w, z2 = z + d, y1 = y0 + h;
        // top, front (+z), back (-z), right (+x), left (-x)
        quad(new double[][] {{x, y1, z}, {x2, y1, z}, {x2, y1, z2}, {x, y1, z2}}, new double[] {0, 1, 0}, c, glow);
        quad(new double[][] {{x, y0, z2}, {x2, y0, z2}, {x2, y1, z2}, {x, y1, z2}}, new double[] {0, 0, 1}, c, glow);
        quad(new double[][] {{x, y0, z}, {x2, y0, z}, {x2, y1, z}, {x, y1, z}}, new double[] {0, 0, -1}, c, glow);
        quad(new double[][] {{x2, y0, z}, {x2, y0, z2}, {x2, y1, z2}, {x2, y1, z}}, new double[] {1, 0, 0}, c, glow);
        quad(new double[][] {{x, y0, z}, {x, y0, z2}, {x, y1, z2}, {x, y1, z}}, new double[] {-1, 0, 0}, c, glow);
    }

    /** A flat decoration on the FRONT (+z) side of something, e.g. eyes on a robot's face. */
    public void addFrontDecal(double x, double y, double z, double w, double h, Color c) {
        // depth bias of 4 nudges it in front of the surface it sits on
        quad(new double[][] {{x, y, z}, {x + w, y, z}, {x + w, y + h, z}, {x, y + h, z}}, new double[] {0, 0, 1}, c, true, 4);
    }

    // ===================== rotated parts (for robots that turn) =====================

    /**
     * A box that is turned by 'yaw' radians around the point (px, pz) on the floor.
     * The box is described in the robot's OWN directions: lx/lz are left-right/back-front
     * offsets from (px, pz), where +lz is the robot's front.
     */
    public void addRotBox(double px, double pz, double yaw, double lx, double lz, double w, double d,
                          double y0, double h, Color c, boolean glow) {
        if (culled(px, y0 + h / 2, pz, 40)) return;
        double y1 = y0 + h;
        double[] a = rot(px, pz, yaw, lx, lz), b = rot(px, pz, yaw, lx + w, lz),
                 cc = rot(px, pz, yaw, lx + w, lz + d), dd = rot(px, pz, yaw, lx, lz + d);
        double[] front = rotDir(yaw, 0, 1), back = rotDir(yaw, 0, -1), rightN = rotDir(yaw, 1, 0), leftN = rotDir(yaw, -1, 0);
        quad(new double[][] {{a[0], y1, a[1]}, {b[0], y1, b[1]}, {cc[0], y1, cc[1]}, {dd[0], y1, dd[1]}}, new double[] {0, 1, 0}, c, glow);
        quad(new double[][] {{dd[0], y0, dd[1]}, {cc[0], y0, cc[1]}, {cc[0], y1, cc[1]}, {dd[0], y1, dd[1]}}, front, c, glow);
        quad(new double[][] {{a[0], y0, a[1]}, {b[0], y0, b[1]}, {b[0], y1, b[1]}, {a[0], y1, a[1]}}, back, c, glow);
        quad(new double[][] {{b[0], y0, b[1]}, {cc[0], y0, cc[1]}, {cc[0], y1, cc[1]}, {b[0], y1, b[1]}}, rightN, c, glow);
        quad(new double[][] {{a[0], y0, a[1]}, {dd[0], y0, dd[1]}, {dd[0], y1, dd[1]}, {a[0], y1, a[1]}}, leftN, c, glow);
    }

    /** A flat decoration (eyes, chest panel) on the front face of a rotated part. */
    public void addRotDecal(double px, double pz, double yaw, double lx, double ly, double lzFront,
                            double w, double h, Color c) {
        double[] a = rot(px, pz, yaw, lx, lzFront + 0.5), b = rot(px, pz, yaw, lx + w, lzFront + 0.5);
        quad(new double[][] {{a[0], ly, a[1]}, {b[0], ly, b[1]}, {b[0], ly + h, b[1]}, {a[0], ly + h, a[1]}},
             rotDir(yaw, 0, 1), c, true, 4);
    }

    /** A flat shape lying on the floor (used for soft shadows), corners given as {x, z} pairs. */
    public void addFloorPoly(double[][] xz, double height, Color c) {
        Face face = new Face();
        face.pts = new double[4][];
        for (int i = 0; i < 4; i++) face.pts[i] = new double[] {xz[i][0], height, xz[i][1]};
        face.color = c;
        ground.add(face);
    }

    private static double[] rot(double px, double pz, double yaw, double lx, double lz) {
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        return new double[] {px + lx * cos + lz * sin, pz - lx * sin + lz * cos};
    }

    private static double[] rotDir(double yaw, double lx, double lz) {
        double[] r = rot(0, 0, yaw, lx, lz);
        return new double[] {r[0], 0, r[1]};
    }

    private void quad(double[][] pts, double[] normal, Color c, boolean glow) {
        quad(pts, normal, c, glow, 0);
    }

    private void quad(double[][] pts, double[] normal, Color c, boolean glow, double depthBias) {
        // center of the face
        double mx = 0, my = 0, mz = 0;
        for (double[] p : pts) { mx += p[0]; my += p[1]; mz += p[2]; }
        mx /= 4; my /= 4; mz /= 4;

        // back-face culling: skip faces pointing away from the camera
        double toCamX = camX - mx, toCamY = camY - my, toCamZ = camZ - mz;
        if (normal[0] * toCamX + normal[1] * toCamY + normal[2] * toCamZ <= 0) return;

        Face face = new Face();
        face.pts = pts;
        face.color = fog(glow ? c : shade(c, normal), mx, my, mz);
        face.depth = Math.sqrt(toCamX * toCamX + toCamY * toCamY + toCamZ * toCamZ) - depthBias;
        face.outline = !glow;
        faces.add(face);
    }

    /** Blends a color toward the fog color the farther away it is. */
    private Color fog(Color c, double x, double y, double z) {
        if (fogDist <= 0) return c;
        double dist = Math.sqrt((x - camX) * (x - camX) + (y - camY) * (y - camY) + (z - camZ) * (z - camZ));
        double t = Math.min(1, Math.max(0, (dist - fogDist * 0.35) / (fogDist * 0.65)));
        t = t * t;
        return new Color((int) (c.getRed() + (fogColor.getRed() - c.getRed()) * t),
                         (int) (c.getGreen() + (fogColor.getGreen() - c.getGreen()) * t),
                         (int) (c.getBlue() + (fogColor.getBlue() - c.getBlue()) * t), c.getAlpha());
    }

    /** Brighter when the face points toward the light. */
    private static Color shade(Color c, double[] normal) {
        double light = 0.5 + 0.55 * Math.max(0, dot(normal, LIGHT));
        return new Color(clamp(c.getRed() * light), clamp(c.getGreen() * light), clamp(c.getBlue() * light), c.getAlpha());
    }

    // ===================== drawing =====================

    public void render(Graphics2D g) {
        for (Face f : ground) drawFace(g, f);
        faces.sort((a, b) -> Double.compare(b.depth, a.depth)); // farthest first
        for (Face f : faces) drawFace(g, f);
    }

    private void drawFace(Graphics2D g, Face f) {
        // move corners into camera space
        double[][] cam = new double[4][];
        boolean anyInFront = false;
        for (int i = 0; i < 4; i++) {
            cam[i] = toCamera(f.pts[i][0], f.pts[i][1], f.pts[i][2]);
            if (cam[i][2] > NEAR) anyInFront = true;
        }
        if (!anyInFront) return; // completely behind the camera

        // near-plane clipping (Sutherland-Hodgman): keep only the part in front of the camera
        double[][] poly = new double[8][];
        int n = 0;
        for (int i = 0; i < 4; i++) {
            double[] a = cam[i], b = cam[(i + 1) % 4];
            boolean aIn = a[2] > NEAR, bIn = b[2] > NEAR;
            if (aIn) poly[n++] = a;
            if (aIn != bIn) { // edge crosses the near plane: add the crossing point
                double t = (NEAR - a[2]) / (b[2] - a[2]);
                poly[n++] = new double[] {a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, NEAR};
            }
        }
        if (n < 3) return;

        int[] xs = new int[n], ys = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = (int) Math.round(screenCX + poly[i][0] * focal / poly[i][2]);
            ys[i] = (int) Math.round(screenCY - poly[i][1] * focal / poly[i][2]);
        }
        g.setColor(f.color);
        g.fillPolygon(xs, ys, n);
        if (f.outline) {
            g.setColor(f.color.darker());
            g.drawPolygon(xs, ys, n);
        }
    }

    // ===================== small math helpers =====================
    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalize(double[] v) {
        double len = Math.sqrt(dot(v, v));
        return new double[] {v[0] / len, v[1] / len, v[2] / len};
    }

    private static int clamp(double v) { return (int) Math.max(0, Math.min(255, v)); }
}
