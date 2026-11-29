# Robot Escape Room 3D (pure Java, 2 players)

## Play it on a website (GitHub Pages)
`index.html` + `RobotEscape.jar` make a web page that runs the game in the browser using CheerpJ.
1. Upload everything in this folder to a GitHub repository.
2. Repository **Settings -> Pages -> Source: Deploy from a branch -> main -> / (root) -> Save**.
3. After a minute or two the game is at `https://YOUR-USERNAME.github.io/REPO-NAME/`.
If you change the code, run `bash build-jar.sh` and upload the new `RobotEscape.jar`.

## How to run
Put all the `.java` files from `src/` in one folder/project (no packages needed), then run `Main`.

From a terminal inside `src/`:
```
javac *.java
java Main
```
In IntelliJ / VS Code / Eclipse: create a project, copy the files into the `src` folder, run `Main.java`.

## Controls
Split screen: Player 1 is the LEFT screen, Player 2 is the RIGHT screen.
Each player has a Roblox-style camera behind their own robot.

| | Drive forward / back | Turn left / right | Action (levers) |
|---|---|---|---|
| Player 1 | W / S | A / D | E |
| Player 2 | UP / DOWN | LEFT / RIGHT | ENTER |

Press **M** to mute or unmute the sound.

## How the code is organized (read in this order)
1. **Main.java**: makes the window and starts the game.
2. **GameState.java**: list of every screen (title, story, playing, etc.).
3. **Sound.java**: all sound effects, generated from math (square/sine/noise waves). No audio files.
4. **Input.java**: tracks which keys are held, so 2 players can share one keyboard.
5. **GamePanel.java**: the game loop. Every ~16 ms it calls `update()` (logic) and `repaint()` (drawing). One big `switch (state)` decides what happens on each screen.
6. **Scene.java**: the homemade 3D engine. Turns 3D boxes into 2D shapes on screen (see "How the 3D works" below).
7. **Robot.java**: movement physics, animation (the `Pose` class), and the 3D model built from boxes.
8. **Room.java**: abstract parent class shared by all rooms: timer, door, stars, failing, camera, and effects (shake, flash, sparks, popups).
9. **ColorGridRoom.java** (Room 1), **LeverMazeRoom.java** + **Lever.java** (Room 2), **LaserRoom.java** + **Laser.java** (Room 3). Each one extends `Room`.

## How the 3D works (no libraries, just math + Java2D)
- The game LOGIC is still on a flat floor (x, y). The 3D is only how it's DRAWN: game y becomes 3D depth (z), plus a height.
- Everything is built from boxes (`addBox`) and floor rectangles (`addFloorRect`). Each box = 5 flat faces.
- **Projection**: each 3D corner is turned into a screen point. Far away = divided by a bigger depth = smaller on screen (`project()`).
- **Back-face culling**: faces pointing away from the camera are skipped.
- **Painter's algorithm**: faces are sorted farthest-to-nearest and drawn in that order, so close things cover far things.
- **Shading**: each face gets brighter the more it points at the light, which makes boxes look solid.
- Camera settings are in `Scene.gameCamera()`.

## Third-person camera (Room.followCamera)
- The camera sits behind the robot and a little above it, looking past its head.
- It swings around smoothly to stay behind the robot (`camYaw` follows `heading`).
- If a wall is between the robot and the camera, the camera slides in closer so you never look at the back of a wall.
- It never goes higher than the walls, so you can't see over the maze.
- **Near-plane clipping** (Scene.drawFace): parts of shapes behind the camera are cut off so close walls draw correctly.
- **Fog + culling**: far-away things fade into darkness and aren't drawn at all, and things off the side of the screen are skipped. This keeps 2 cameras fast.

## How the maze is generated (LeverMazeRoom)
- Grid of 12 x 7 cells, every wall starts up.
- **Recursive backtracker**: walk to a random unvisited neighbor, knock down the wall between, repeat; when stuck, back up. Every cell ends up reachable.
- Levers and clue terminals go in **dead ends** (cells with one opening), picked to be spread far apart.
- A few extra walls are knocked down to make loops, and conveyor belts are placed in straight corridors.
- A brand-new maze is made every attempt.

## How the robot movement works
- **Tank controls**: forward/back drives the way the robot faces; left/right turns it.
- **Acceleration**: speed moves toward the target a little each frame (`approach()`), so robots speed up and slow down smoothly.
- **Motor turning**: turning speed also ramps up and down (`TURN_ACCEL`), like a servo motor spinning up.
- **Walk cycle**: `walkPhase` increases as the robot moves; `sin(walkPhase)` lifts the legs, swings the arms and bounces the body.
- **Idle**: the head picks a new direction every 1-2 seconds and turns there; eyes blink randomly.
- **Antenna spring**: a spring formula (force = -k*position - damping*velocity) makes the LED wobble when you start or stop.

## Game feel ("juice")
- Screen shake = the camera is moved randomly a few pixels, shrinking each frame.
- Flash = a see-through colored rectangle over the screen that fades out.
- Sparks = small glowing 3D boxes with velocity and gravity that bounce on the floor.
- Gravity flip = the camera ROLLS upside down (`roll` in Scene). The robot still turns the same way in the world, so on screen left and right feel reversed.

## Key ideas to be able to explain
- **Game loop**: `javax.swing.Timer` calls `actionPerformed` 60x/second. `dt` = seconds since the last frame, so speed and timers work the same on any computer.
- **Inheritance / polymorphism**: `GamePanel` only calls `rooms[roomIndex].update()` / `.draw()`. It doesn't know which room it is.
- **Collision**: `Rectangle.intersects()`. Robots move X then Y separately so they slide along walls.
- **State machine**: `GameState` enum + `changeState()`.
- **Gravity flip**: `controlsFlipped` multiplies movement by -1.
- **Scoring tiles only on entry**: `lastTileP1/P2` remember the last tile, so standing still doesn't farm charge.

## Easy things to tweak
- Overall clock: `MIDNIGHT_SECONDS` in GamePanel
- Room time limits: `super(60)` in each room's constructor
- Charge per tile / penalty: `checkStep()` in ColorGridRoom
- Laser speeds and timing: `setupRoom()` in LaserRoom
- Maze walls: constructor of LeverMazeRoom (x, y, width, height)
- Camera distance/height: `followCamera()` in Room.java
- How far you can see: `fogDistance()` (the maze uses a shorter one)
- Maze size / number of loops / conveyors: top of LeverMazeRoom.java
- Robot speed / acceleration / turning: constants at the top of Robot.java
- Story text: `OPENING_STORY` and `BETWEEN_ROOMS` in GamePanel
- Sounds: the list at the top of Sound.java (frequency, length, volume)
- Robot looks: `Robot.addModel()`
