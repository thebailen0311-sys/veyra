# Glasune

<img src="launcher/glasune.png" width="120" alt="The Glasune logo: a glass moon holding a drop">

Called Veyra until version 1.5.9.

A Minecraft client for Fabric with its own launcher. Matte black menu, light effects in the world, a movable HUD, cosmetics and practice bots.

Minecraft 1.21.11, 26.1.2, 26.2 and 26.3. Windows for the launcher.

## Install

1. Download `GlasuneLauncher.exe` from the latest release.
2. Make an instance, pick a version and choose the PvP or the Legit client.
3. Press Play. In the game, Right Shift opens the menu.

You need Java 21 for 1.21.11 and Java 25 for 26.x. `SHA256SUMS.txt` in every release lists the checksums. To use another launcher, put the jar for your version and Fabric API into the `mods` folder.

## Two editions

**Legit** has the visuals, HUD, hitboxes, combo and reach display, name tags, cosmetics and speed settings. It has no combat help, no ESP and nothing that shows through walls. Start the jar with `-Dglasune.edition=legit` to get it without the launcher.

**PvP** adds combat modules, macros, ESP and sparring bots. Most servers forbid these and will ban you for them. Use them in single player, against the bots or where the server allows them. Glasune does not hide from anticheats.

## What is in it

- **World Look**: neon rain, deep sea, storm, blood moon, matrix, void and more over the whole world. *Moods* set sky, world, colours and theme with one click.
- **Armour Shader**: liquid metal, plasma, crystal, lava, galaxy or circuits on worn armour.
- **Swing Style**: your own swing animations and light behind the blade.
- **My Model**: a 3D model instead of the block figure. Tung Tung Tung Sahur, the Big Guy and the Fat Guy are built in (`tools/characters.py` makes them), each with a finisher of its own. Your own model is read from `config/glasune-person` and stays on your computer unless you switch on Others see it.
- **Emotes**: hold the Emotes key for the wheel. Take the L, Griddy, Twerk, Scuba, Floss, Dab, Wave, Sit, 6 7, Bad Dog, Toilet, GG EZ.

All of this shows only on your own screen.

**Friends** (O, or the button on the title and pause screen): works on the home server, the address in `assets/halcyon/home.txt`. There, players with Glasune see each other's icon in the player list and over the head, and each other's emotes. This needs nothing on the server: the client hides a sign in the skin layer settings it sends anyway. Every other server gets the normal settings. "Emotes on Tide MC" in the Friends module switches it off. Whoever runs the server could read the sign too.

Cosmetics and walk styles of others, friend lists, messages and sounds players put in themselves need the plugin: `sh plugin/build.sh` makes `dist/GlasuneFriends-1.3.0.jar`; put it into the `plugins` folder of a Paper 1.21 or newer server and restart. It keeps names, a hash of each player's key, friend lists, the last 60 messages per pair and shared emote sounds in its own folder. Friends show as online only while both are on that server.

With the same plugin players **without** Glasune see the emotes too: a copy of the dancer made of display entities, with the props, the letters and the mess. `emotes-for-everyone: false` in its `config.yml` switches that off. Their client has no sounds for it; `sound-pack` in the same file takes the address of `dist/GlasuneSounds.zip` and offers it to them when they join.

`relay/` is an optional other way that covers all servers (Cloudflare Workers): run `npx wrangler deploy` there and put its address, as `wss://...`, into `assets/halcyon/relay.txt` of every version before building; `config/glasune-relay.txt` overrides it. While you are online the relay knows your name, id, server and emote. `node relay/test.js` tests it.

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
