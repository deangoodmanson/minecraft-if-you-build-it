# If You Build It

A server-side Fabric mod for Minecraft 1.21.8 that turns a base into a town.
Villager Households rent your houses and work your jobs, paying rent in
diamonds by default. Ore Mines turn wages into ore. A live Score unlocks
Charter Tiers as the town grows.

![A certified house](site/images/house.png)

**[Read the player guide](https://OWNER.github.io/REPO/)** — replace
`OWNER/REPO` with this repository's path after the first push.

## Install

- A Fabric server on Minecraft 1.21.8, with [Fabric
  API](https://modrinth.com/mod/fabric-api) installed.
- Drop the mod jar in the server's `mods/` folder.
- Java clients need nothing extra. Bedrock clients join through
  [Geyser-Fabric](https://geysermc.org/).

## Config

`config/ifybi.toml` ships complete — every tuning value the mod uses. Two
lines under `[rating]`, `url` and `key`, point at a separate rating service
that is not part of this repository; without them the Reviewer and the Agent
run with beauty and Appeal held constant. To rate with your own
[Ollama](https://ollama.com) server instead, see
[the local rating service](docs/local-rating.md).

## Build from source

Java 21 or newer on your `PATH` (or in `JAVA_HOME`), then:

```sh
./gradlew build
```

The build fetches a JDK 21 toolchain on its own if the machine has none.

The mod jar lands in `mod/build/libs/`.

## Status

Early. Versions are pinned to Minecraft 1.21.8.

## License

Apache-2.0. See [LICENSE](LICENSE).

The guide's pictures are renders made from the game's own block textures.
