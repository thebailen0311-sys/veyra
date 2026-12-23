# Veyra

A Minecraft client for Fabric with its own launcher. Matte black menu, light effects in the world, a movable HUD, cosmetics and practice bots.

Minecraft 1.21.11, 26.1.2, 26.2 and 26.3. Windows for the launcher.

## Install

1. Download `VeyraLauncher.exe` from the latest release.
2. Make an instance, pick a version and choose the PvP or the Legit client.
3. Press Play. In the game, Right Shift opens the menu.

You need Java 21 for 1.21.11 and Java 25 for 26.x. `SHA256SUMS.txt` in every release lists the checksums. To use another launcher, put the jar for your version and Fabric API into the `mods` folder.

## Two editions

**Legit** has the visuals, HUD, hitboxes, combo and reach display, name tags, cosmetics and speed settings. It has no combat help, no ESP and nothing that shows through walls. Start the jar with `-Dveyra.edition=legit` to get it without the launcher.

**PvP** adds combat modules, macros, ESP and sparring bots. Most servers forbid these and will ban you for them. Use them in single player, against the bots or where the server allows them. Veyra does not hide from anticheats.

## What is in it

- **World Look**: neon rain, deep sea, storm, blood moon, matrix, void and more over the whole world. *Moods* set sky, world, colours and theme with one click.
- **Armour Shader**: liquid metal, plasma, crystal, lava, galaxy or circuits on worn armour.
- **Swing Style**: your own swing animations and light behind the blade.
- **My Model**: your own rigged 3D model instead of the block figure. It is read from `config/veyra-person` and never leaves your computer.
- **Emotes**: hold the Emotes key for the wheel. Take the L, Griddy, Twerk, Scuba, Floss, Dab, Wave, Sit.

All of this shows only on your own screen.

Other Veyra players can see your icon and emotes if both use the same relay. `relay/relay.py` is that server; it is off until you enter an address, and it gets your player id, a hash of the server address and the emote.

## Build

```
sh launcher/build.sh
```

builds the four jars and the launcher into `dist/`. It needs a JDK 21, a JDK 25 and the .NET Framework 4 compiler that comes with Windows. The paths to the JDKs are in the `gradle.properties` files. Put `owner/name` of the GitHub repository into `launcher/repo.txt` first if the launcher should look for updates there.

| Folder | What is in it |
|---|---|
| `src/` | client for 1.21.11 |
| `versions/` | the same client for 26.1.2, 26.2 and 26.3 |
| `launcher/` | launcher in C# and WPF |
| `tools/` | scripts that make the textures, font and sounds |

Not affiliated with Mojang or Microsoft. The Schibsted Grotesk and Inter fonts are under the SIL Open Font License.
