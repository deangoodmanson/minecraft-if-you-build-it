# ADR-0009: The rating service is a Java subproject with its own renderer

**Status:** Proposed · **Date:** 2026-09-10

## Context

[06 Rating Service](../06-rating-service.md) describes the one part of the
product that leaves the Minecraft server: it renders a town's exported blocks,
describes each render with a small model, judges the descriptions with a larger
one, and hands back a rubric. Two things about it were left open, and the M4
plan in the [Roadmap](../05-roadmap.md) made settling them phase A.

**What language.** 06's open questions say "TypeScript is natural if deepslate
is the renderer; Python if Chunky wins" — that is, the renderer decides. But
the service's other job is reading the export, and the export is a vanilla
structure NBT that the mod writes. ADR-0007 already fixes one toolchain for
this repository: Java 21, Gradle, two subprojects with the ADR-0005 boundary
between them. Adding a second language buys a second build, a second test
runner, a second dependency file, a second set of conventions, and a second
place for the export format to be understood slightly differently.

**What renderer.** 06 named deepslate as the default and Chunky as the
showpiece option. Chunky was dropped before the spike: a path tracer needs a
world on disk and minutes per frame for a picture a small model looks at for
one call. That left deepslate, the JavaScript structure renderer, run headless
under node with `gl` — against a candidate 06 had not considered, a software
isometric renderer written in Java inside the service, reading vanilla block
models and textures from a Minecraft client jar.

The renderer is the annoying dependency to run (06, "Deployment"), so this
choice decides how hard the service is to self-host, which is the v1
deployment.

The M4 render spike built both and measured them:
[docs/m4/render-spike.md](../m4/render-spike.md).

## Decision

**The rating service is a third Gradle subproject, `service/`, in plain Java
21**, alongside `rules` and `mod`. `include 'service'` in `settings.gradle`;
`service/build.gradle` mirrors `rules/build.gradle`. Package root
`ifybi.service`. JUnit 5. No Minecraft on the classpath, enforced the same way
ADR-0005 and ADR-0007 enforce it for `rules`: by the dependency block.

`service` depends on neither `rules` nor `mod`, and neither depends on it. It
never runs inside the game; it is deployed on its own.

**Gson (Apache-2.0) is its only third-party dependency**, pinned in
`gradle.properties`. It parses vanilla block model JSON and the OpenRouter API.
Anything else must be argued for.

**The renderer is our own software isometric renderer**, `ifybi.service.render`,
reading vanilla blockstates, block models and textures out of a **Minecraft
client jar** at run time. The jar is located by `-Difybi.clientJar`, then
`$IFYBI_CLIENT_JAR`, then Loom's cache, then a launcher install; nothing from
the game is copied into this repository. It renders a structure export by
turning every model `element` into textured quads, culling faces against solid
neighbours, and rasterising with a depth buffer, vanilla's per-face shading
constants and a sorted translucent pass. Three cameras: a fixed isometric for
Sections, an overhead, and an eye-level street shot.

**deepslate is rejected.** It works — the spike got it rendering all four
templates at all three angles — but it needs a headless GL context, which needs
Xvfb and Mesa in every container, and it is 80 to 190 times slower per render
on the same inputs (about 4 to 10 seconds for one Section, against 60 to 80
milliseconds).

**Model calls go through OpenRouter's OpenAI-compatible chat completions API**,
`anthropic/claude-haiku-4.5` to describe and appraise, `anthropic/claude-sonnet-5`
to judge, `temperature: 0`, structured output via strict
`response_format: json_schema`, which the spike confirmed both models honour.
The key is read from `OPENROUTER_API_KEY` in the environment and is never
written to a file or a log.

## Consequences

- One toolchain. `./gradlew build` builds and tests the whole product,
  including the service, on a fresh checkout with a JDK 21.
- The export format is understood by one kind of code on both sides of the
  wire. A change to what the mod exports is a change to two Java classes, and
  the round-trip test that holds them together is a Java test.
- A render is an in-process method call, not a subprocess with JSON over argv
  and a PNG on disk. The job queue in phase C gets much simpler, and a render
  can be a `CompletableFuture` rather than a process pool.
- **The renderer is ours to maintain.** When Minecraft changes its model or
  blockstate JSON — 1.21.9 already reshapes blockstates — nobody else fixes it
  for us. The failure mode is at least loud: a block goes missing from a
  picture, and the `Sampler` fixture test is there to catch it.
- The service needs a Minecraft client jar to run. That is a licence and a
  download, not a redistribution: the jar stays wherever the operator's
  toolchain put it, and a `docker compose` self-host has to fetch it from
  Mojang's version manifest, which is not implemented yet.
- Fidelity is close to vanilla but not vanilla. Ambient occlusion, block light,
  shadows and `uvlock` are absent; chests, beds, signs and banners are drawn as
  plausible boxes because their vanilla block models are empty; fluids are
  synthesised. Every one is listed in the spike notes. If a render ever needs
  to be a showpiece rather than a thing a small model looks at, this is the
  wrong renderer and a path tracer is the right one.
- A renderer change invalidates every cached render and description (06,
  "Rendering"). Owning the renderer means we control when that happens, and
  also means we can do it by accident. The renderer needs a version stamp in
  the cache key, which phase C must add.
- Java's `BufferedImage` and `ImageIO` cover decoding textures and writing
  PNGs, so no image library is needed. `javax.imageio` is headless-safe; the
  service must still run with `-Djava.awt.headless=true`.
- The service is not on the ADR-0005 boundary at all. It has no Snapshot, no
  Effects and no server thread. It is a batch pipeline, and it should be
  allowed to look like one.

## Alternatives

- **TypeScript with deepslate**, 06's default. The renderer would be someone
  else's problem and the model SDKs are best in that ecosystem. Rejected on
  the numbers: a headless GL context in every container, and seconds per
  Section where the alternative is milliseconds. A City is two dozen Sections,
  so this is minutes against seconds on a first Visit.
- **Python with Chunky.** Beautiful renders, minutes per frame, a world
  directory to write, and a JVM in the container anyway. Right for a showpiece
  render if one is ever wanted; wrong for the describer's input. Dropped before
  the spike.
- **A fourth subproject split, `renderer` and `service`.** Premature, and the
  same argument ADR-0007 makes against three: the one boundary that exists is
  ADR-0005's, and this is entirely on one side of it.
- **Bundling the vanilla assets into the service image.** Faster to start and
  no jar to find. Rejected: Minecraft's assets are not ours to redistribute.
- **First-party Anthropic SDK instead of OpenRouter.** Fewer hops and prompt
  caching is better documented. Rejected for now because OpenRouter keeps the
  model ids in configuration rather than in a dependency, and the whole client
  is one class over the JDK's `HttpClient`, so swapping it later is cheap.
