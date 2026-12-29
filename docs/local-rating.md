# Local rating service

**Status:** Working, new · **Last updated:** 2026-12-29

The Agent's Appeal and the Reviewer's beauty score come from a rating service
outside the game ([08](mechanics/08-reviewer-and-scoring.md),
[14](mechanics/14-agent.md)). The project's own service is not in this
repository and uses paid cloud models. This one, in `tools/local-rating/`, uses
an [Ollama](https://ollama.com) server you run yourself. Nothing leaves your
network and there is no bill per rating.

The mod does not change. It speaks the same `/v1` contract to either service.

## Run it

You need an Ollama server with a model that can read pictures. `gemma4:12b` is
the default and needs about 8 GB of graphics memory.

```sh
ollama pull gemma4:12b                       # on the Ollama machine, once

export LOCAL_RATING_OLLAMA=http://my-gpu-box:11434
./gradlew :local-rating:run --args=check     # is it ready?
./gradlew :local-rating:run                  # start the service
```

Then point the game at it. For the development server:

```sh
IFYBI_RATING_URL=http://127.0.0.1:8470 ./gradlew :mod:runServer
```

For an installed server, set `url` under `[rating]` in `config/ifybi.toml` and
run `/ifybi reload`.

To rate one template without starting the game, and save the pictures the model
saw:

```sh
./gradlew :local-rating:run --args="try /full/path/to/town.snbt /tmp/pictures"
```

## Settings

All are environment variables.

| Variable | Default | Meaning |
|---|---|---|
| `LOCAL_RATING_OLLAMA` | `http://127.0.0.1:11434` | The Ollama server |
| `LOCAL_RATING_MODEL` | `gemma4:12b` | Any Ollama model with the vision capability |
| `LOCAL_RATING_BIND` | `127.0.0.1` | Address to listen on. Set a key before opening it up |
| `LOCAL_RATING_PORT` | `8470` | Port to listen on |
| `LOCAL_RATING_KEY` | none | When set, must equal `[rating] key` |
| `LOCAL_RATING_DATA` | `run`, in `tools/local-rating/` | Saved answers and unfinished jobs |

Ollama has no password of its own. If it runs on another machine, let only your
private network reach it. With Tailscale, run this on the Ollama machine:

```sh
sudo tailscale serve --bg --tcp 11434 tcp://127.0.0.1:11434
```

Then use the machine's short name or its Tailscale IP address. Ollama answers the
full `*.ts.net` name with 403.

## How it works

1. **Draw.** Each Section is drawn from above its south-east corner, and the
   whole town from overhead and from the Town Hall down its longest road. A
   House is drawn from its front corner and the opposite one.
2. **Describe.** The model fills in a form of plain facts for each picture. It is
   also given the exact count of every block in view, because a small model
   misnames materials it only sees.
3. **Judge.** The model scores the town from those notes alone. A House is scored
   straight from its two pictures.

Decisions, and why:

- **The pictures use flat colours, not Minecraft's textures.** The game's own
  art needs a client jar and may not be redistributed. The cost is that two
  similar materials can look alike, which the block counts make up for.
- **One job at a time.** One graphics card gains nothing from two, and the mod asks
  five game days ahead.
- **A job is written to disk before it is accepted.** If Ollama is off, the job
  waits and tries every 30 seconds. If this service stops, the job resumes when it
  starts.
- **Every answer is saved under a hash of its whole question.** An unchanged
  Section is never asked about twice, and a new model or prompt starts fresh.
  Delete the data folder to rate everything again.
- **An unusable answer is asked for again, up to three times.** Then the job fails
  and the mod carries on as if there were no answer.
- **Java and Gson only**, the same choice as [ADR-0009](adr/0009-rating-service-in-java.md).

`GET /health` says whether Ollama and the model are ready and how many jobs are
waiting. It needs no key.

## Limits

- **Scores are only comparable from the same model on the same machine.** Two
  builds both named `gemma4:12b` gave the same sample town 69 and 53. Neither
  compares with the cloud service. Pick one setup and keep it.
- **A 12B model makes mistakes.** It can credit a roof to the wrong material or
  repeat stock advice. The game limits the damage: beauty is a quarter of the
  Score, and Appeal moves the top rent by a quarter at most.
- **Comparisons between towns are not implemented.** The mod does not ask for any
  yet.
- **Signs are drawn blank, and mobs, paintings, and item frames are missing,**
  because the mod does not send them.
