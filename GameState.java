/** Every "screen" the game can be on. GamePanel switches between these. */
public enum GameState {
    TITLE,
    STORY,
    STORY_SCENE,   // short story between rooms
    CHARACTER_SELECT,
    INSTRUCTIONS,
    PLAYING,
    ROOM_FAILED,
    ROOM_CLEARED,
    FINAL_DOOR,
    WIN,
    GAME_OVER
}
