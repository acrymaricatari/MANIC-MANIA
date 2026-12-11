# CS180 Project 5

Colin Sirait

# Twist

My added feature for this game are three powerups, with one being a damage multiplier, 
a shotgun-firing mode, and one that clears all obstacles within the player's radius.


# Decomposition
| # | Step | Oracle |
| ---- | ---- | ---- | 
| 1 | Making screen and rendering player | eyes |
| 2 | Arrow-key / WASD movement | eyes |
| 3 | Collisions (walls block) | test / run |
| 4 | Rendering Level 1 Enemy (Easy Difficulty) | eyes + run |
| 5 | Rendering Level 1 Enemy's Attack Patterns (Easy Difficulty) | eyes + run | 
| 6 | Collisions (player's bullets hits enemy) | test / run |
| 7 | Collisions (enemy's bullets hits player) | test / run |
| 8 | Score, Enemy health, Lives counter, and Enemy text | test / run |
| 9 | Enemy movement + Lose Condition | test / run |
| 10 | Level complete condition + add extra life + onto next level | run |
| 11 | Rendering Level 2 Enemy (Medium Difficulty) | eyes + run |
| 12 | Rendering Level 2 Enemy's Attack Patterns (Medium Difficulty) | eyes + run | 
| 13 | Rendering Level 3 Enemy (Hard Difficulty) | eyes + run |
| 14 | Rendering Level 3 Enemy's Attack Patterns (Hard Difficulty) | eyes + run | 
| 15 | Title screen | eyes |
| 16 | Animation | eyes |
| 17 | Adding damage increaser when closer to enemy | test / run |
| 18 | Changing background color each level | eyes |
| 19 | Twist, part 1: Damage multiplier powerup | test / run |
| 20 | Twist, part 2: Shotgun-firing mode powerup | test / run |
| 21 | Twist, part 3: Obstacle clearing powerup | test / run |
| 22 | Optimization for consistent performance (FPS drops) | eyes + run |

# Requirement

| Requirement | Where to see it |
| ---- | ---- |
| Two kinds of opponents | Boss for each level with its own attack phase. Bosses also shoot patterns of pellets at the player. |
| Three kinds of things in the world | Pellets shot from the enemy. Pellets shot from the player. Three consumeable powerups (TWIST) |
| Three stages | Levels 1 to 3. Press "N" to skip to the next level. |
| Animation | The player has a two frame idle cycle. Each boss has one idle frame, along with a three-frame attacking cycle. |
| Twist | Three powerups, with one being a damage multiplier, a shotgun-firing mode, and one that clears all obstacles within the player's radius. |

# Entries

> ## Entry 2: Arrow-key / WASD movement
> **Prompt(s):** "add arrow key and wasd movement to the player", "WASD triggers this error: 2026-12-08 21:12:06.257 java[48523:28321526] error messaging the mach port for IMKCFRunLoopWakeUpReliable"  <br>
> **Result:** First prompt went well, with the WASD and arrow keys moving the player sprite (with circle hitbox) as expected. However, I saw a console message pop up whenever I used any of the WASD keys. With this, I asked Zoo Code in the 2nd prompt about this message, where it says that the message is completely harmless. Plus, it also added wall collisions for me (Entry 3). <br>
> **Verified by:** ran java Main.java, used arrow keys which moved the player, and used WASD, which moved the player with console commands popping up. The player also cannot go beyond the walls, verifying the collision feature.<br>
> **Went Wrong:** Zoo Code knew more than me when it came to diagnosing the issue, where I was wrong in believing that the message was an actual error. However, in trying to silence said message, it failed in its attempts and the message still lingers. <br>

> ## Entry 5: Rendering Level 1 Enemy's Attack Patterns (Easy Difficulty)
> **Prompt(s):** "make another attack pattern where it shoots the pellets in a spiral pattern. alternate between these attacks randomly", "each pellet object needs to be deleted once it passes the border" <br>
> **Result:** It created the spiral pattern, however, I noticed that there was no command to remove the pellet sprites once it passed the screen borders. With that, I REJECTED the command, and wrote the second prompt. With the second prompt, it correctly gave a command that removed the sprites upon crossing the border. <br>
> **Verified by:** ran java Main.java, and the program kept the same performance throughout the whole attack phase, verifying that the objects had not stayed in memory after it passed the border. <br>
> **Went Wrong:** I had not specified enough on how the program should handle the pellets that left the screen, only being tunnel-visioned to the confines of the screen. <br>

> ## Entry 8: Score
> **Prompt(s):** "add a score that increases with each successful hit, and if you slightly graze the pellets" <br>
> **Result:** Added a score that increases on each successful hit and when the player grazes enemy pellets. <br>
> **Verified by:** Every single time the player aims at the boss and hits, the score increases. Plus, when the player comes very close to the pellets, it increases the score very marginally, doing as I expected. <br>
> **Went Wrong:** While it correctly implemented the score incrementer, one issue had prevailed; the grazing score kept increasing even though the player was in its invulnerability state. This occurred due to Zoo Code forgetting to prevent the score increasing when the player is dead. <br>

> ## Entry 12: Rendering Level 2 Enemy's Attack Patterns (Medium Difficulty)
> **Prompt(s):** "for levels 2 and 3, add a new attack pattern called "rain". this rains down a ton of pellets vertically downwards at the player", 
"rain mode is impossible, randomize the locations that the pellets are placed, and make some come down at different velocities", "these should fall from the top of the screen, not appear into existence" <br>
> **Result:** At the first prompt, Zoo Code had created an attack pattern that was physically impossible, with zero gaps to fit in between. Not only that, but it wasn't exactly "raining", but moreso falling in the shape of a grid. With that, I sent the second prompt, which helped to specify to Zoo Code what it meant by "rain mode". Unfortunately, the pellets stopped falling from the top and just uncomfortably appeared from thin air, where I made the third prompt to fix that. <br>
> **Verified by:** Through running the code, an X shaped grid with no gaps to squeeze through was generated, leaving no room for the player to move. At the second prompt, Zoo Code had correctly made random velocities for each pellet, but it started its descent in the middle of the screen, spawning in suddenly. With the final prompt, the pellets fell from the top correctly, and rained down naturally with random velocities for each pellet. <br>
> **Went Wrong:** When it comes to describing motion, more specifications need to be made. Pellets "raining" down to an AI model may seem like a hurl of arrows being sent from a medieval army all at once, as opposed to natural rain that comes at different intervals and different speeds. <br>

> ## Entry 15: Title screen
> **Prompt(s):** "make a title screen with the title of the game and description", "the title is too big, make sure it has a margin" <br>
> **Result:** After the first prompt, a title screen was created with the title, description, and even an "enter to start" text. However, it was easy to notice that the title screen was not finished, since the title was extending outside of the borders. Once the second prompt was requested, the issue was fixed. <br>
> **Verified by:** Prior to the second prompt, the value for the title's size was at a large value, but it was switched in favor to a calculation according to the size of the screen (int titleSize = Math.max(24, w / 9);)  <br>
> **Went Wrong:** ZooCode had wrongly interpreted the bounds of the screen with how big it wanted the text to be. Seemingly, it running the code at the end did not verify that the pixels from the title screen was touching the ends of the screen. <br>

> ## Entry 19: Twist, part 1: Damage multiplier powerup
> **Prompt(s):** "add a damage multiplier (1.5x) powerup that randomly shows up in the level.", "the powerups should come with the acts and not appear out of nowhere", "again, the powerups should come WITH the attack, as it moving along with the pellets, not static in the middle of the screen", "make it more rare for the powerup to appear, it shouldnt appear every attack phase" <br>
> **Result:** On the first prompt, the damage multiplier had appeared randomly, but with no motion, and it simply appeared out of the blue in random areas of the screen. Making the second prompt didn't fix that either, as it exhibited the same behavior as the first prompt. The third prompt was when it was finally fixed, and the powerup started moving along with the attacking pellets. With this, the powerup came at every attack phase, basically rendering the exclusivity and rarity of the powerup impossible. The last prompt was made to prevent this. <br>
> **Verified by:** In the code, there was no function that ZooCode made where it had constantly changed the velocity of the powerup, basically making it a static object. While it correctly called the function to spawn in "randomly" during each attack phase, that was all was done in order to accomplish the motion. <br>
> **Went Wrong:** The first prompt was the fault of my own, where I didn't specify how it show randomly show up in the level, it just did as it was told and made the powerups suddenly pop up. However, ZooCode completely misinterpreted my second prompt, wasting time and resources, since it basically produced the same exact result of the first prompt. Additionally, with the random parameter, I never specified what the randomness was based on, leaving the blame to me.  <br>