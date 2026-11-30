import java.util.HashSet;
import java.util.Set;

/**
 * Keeps track of the keyboard.
 *  - isDown(key)     -> true the whole time a key is held (used for movement)
 *  - wasPressed(key) -> true only on the ONE frame the key went down (used for menus/levers)
 * Tracking held keys this way lets two players use one keyboard at the same time.
 */
public class Input {
    private final boolean[] down = new boolean[65536];
    private final Set<Integer> pressedThisFrame = new HashSet<>();

    public void press(int keyCode) {
        if (keyCode < 0 || keyCode >= down.length) return;
        if (!down[keyCode]) pressedThisFrame.add(keyCode); // only count the first press, not key-repeat
        down[keyCode] = true;
    }

    public void release(int keyCode) {
        if (keyCode < 0 || keyCode >= down.length) return;
        down[keyCode] = false;
    }

    public boolean isDown(int keyCode) {
        return keyCode >= 0 && keyCode < down.length && down[keyCode];
    }

    public boolean wasPressed(int keyCode) {
        return pressedThisFrame.contains(keyCode);
    }

    /** Called once at the end of every frame. */
    public void endFrame() {
        pressedThisFrame.clear();
    }
}
