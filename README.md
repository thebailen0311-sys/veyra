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

- **World Look**: the whole world as deep sea, living night, liquid chrome, prism glass, magma core, deep ice, open space, void, eclipse, oil painting or hologram. *Moods* set sky, world, colours and theme with one click.
- **Domain**: bind a key and a dome opens around you with another world inside.
- **Armour Shader**: chrome, plasma, void, prism glass, inferno, nebula or an energy shield on worn armour.
- **Swing Style** and **Impact**: your own swing animations, light behind the blade, hits that bend the screen.
- **Emotes**: hold the Emotes key for the wheel. Take the L, Griddy, Twerk, Scuba, Floss, Dab, Wave, Sit.

The world looks are drawn at half size and brought back along the edges of things. *Detail* on Auto goes down to a third when the frame rate drops. All of this shows only on your own screen.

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

Not affiliated with Mojang or Microsoft. The Inter font is under the SIL Open Font License.
