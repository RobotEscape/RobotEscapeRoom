import java.awt.*;

/** A lever in the maze. Its "clue" is a shape: the number of sides tells you the order. */
public class Lever {
    private final Rectangle area;
    private int sides;
    private boolean pulled;

    public Lever(int x, int y) {
        area = new Rectangle(x, y, 40, 40);
    }

    public void setSides(int s)    { sides = s; }
    public int getSides()          { return sides; }
    public boolean isPulled()      { return pulled; }
    public void setPulled(boolean p) { pulled = p; }
    public Rectangle getArea()     { return area; }

    /** The solid metal base robots bump into. */
    public Rectangle getBase()     { return new Rectangle(area.x + 4, area.y + 10, 32, 20); }

    /** A robot can use the lever if it's touching (or very close to) it. */
    public boolean canReach(Robot r) {
        Rectangle reach = new Rectangle(area.x - 12, area.y - 12, area.width + 24, area.height + 24);
        return reach.intersects(r.getBounds());
    }

    /** 3D model: a metal base with a handle that's UP (red) or pulled DOWN (green). */
    public void addToScene(Scene s) {
        s.addBox(area.x + 4, area.y + 10, 32, 20, 0, 10, new Color(110, 110, 125));
        if (pulled) {
            s.addBox(area.x + 17, area.y + 17, 6, 24, 10, 5, new Color(60, 230, 90));
            s.addBox(area.x + 15, area.y + 36, 10, 8, 10, 8, new Color(60, 255, 90), true);
        } else {
            s.addBox(area.x + 17, area.y + 17, 6, 6, 10, 32, new Color(200, 60, 60));
            s.addBox(area.x + 15, area.y + 15, 10, 10, 42, 9, new Color(255, 70, 70), true);
        }
    }

    /** The clue shape floats above the lever. */
    public void drawClue(Graphics2D g, Scene s) {
        double[] p = s.project(area.x + 20, 78, area.y + 20);
        if (!Scene.isInFront(p)) return;
        drawShape(g, (int) p[0], (int) p[1], 14, sides);
        if (pulled) { // green check mark under pulled levers
            g.setColor(new Color(60, 255, 90));
            g.setStroke(new BasicStroke(3));
            g.drawLine((int) p[0] - 6, (int) p[1] + 24, (int) p[0] - 1, (int) p[1] + 29);
            g.drawLine((int) p[0] - 1, (int) p[1] + 29, (int) p[0] + 8, (int) p[1] + 18);
            g.setStroke(new BasicStroke(1));
        }
    }

    /** Draws a regular polygon with the given number of sides. */
    public static void drawShape(Graphics2D g, int cx, int cy, int radius, int sides) {
        Polygon p = new Polygon();
        for (int i = 0; i < sides; i++) {
            double angle = -Math.PI / 2 + i * 2 * Math.PI / sides;
            p.addPoint(cx + (int) (radius * Math.cos(angle)), cy + (int) (radius * Math.sin(angle)));
        }
        g.setColor(new Color(255, 230, 120));
        g.fillPolygon(p);
        g.setColor(Color.BLACK);
        g.drawPolygon(p);
    }
}
