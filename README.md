# Gielinor Events

The RuneLite plugin for [Gielinor Events](https://YOUR-SITE.netlify.app), a free platform where Old School RuneScape clans run bingos, Sink a Ship games and hide and seek nights. The plugin is for the bingos and Sink a Ship games, and also works for bingos on the Misklikkers clan site.

During a clan event, a drop or a kill that is on **your team's board** is sent with a screenshot, and the tile is ticked off by itself. Everything else stays on your computer.

## How to use it

1. Install **Gielinor Events** from the Plugin Hub.
2. Open the Gielinor Events panel in the side bar and type the **event code** your clan leader gave you (for example `MISK-7Q4F`). Click **Connect**. In more than one event at once? Type all codes, separated by a comma (up to 5).
3. Play. A message in your chat box, and a RuneLite notification, tell you when a tile is ticked off.

**The side panel** shows your event, your team, your points and place, and how long the event still runs. With more than one code, a list at the top picks which event to show. In a **bingo** you see your team's board as a grid of item pictures: green with a tick when done, yellow while waiting for review, and how far you are on tiles that need more than one drop. Hidden iceberg tiles show a question mark. Click a tile to see what counts for it: the items, the boss, the points and who got it. In **Sink a Ship** you see the tasks by difficulty and your cannon shots; click a task to open its explanation under it. The plugin draws nothing on the game screen.

**What counts:**
- **Loot** from bosses, raids and chests.
- **Kill counts**: from the game's kill count message (*Your Vorkath kill count is: 51*), so raids and chests count too. Monsters without such a message count from their loot.
- **The collection log message** (*New item added to your collection log*), for items that do not come in as loot. Turn on the game's collection log notification for this.
- **Pets**: the pet message (*You have a funny feeling…*) says no name, so the plugin takes the pet of the last boss you killed. A pet always goes to the staff for review first.

**No connection?** A drop or kill that cannot be sent waits in a queue (a file in your RuneLite folder, so a restart loses nothing) and is sent as soon as there is a connection, with the time it happened. The panel shows how many wait. Each message has its own id, so it never counts twice. After 6 hours a message is given up; send that drop by hand on the website.

**Settings:** *Event codes*, *Chat messages* (drops of other players: *Everyone in the event*, *My team only*, *Only my own drops* or *Off*; your clan leader decides what is allowed), and *Notify when a drop counts*.

## What the plugin sends, and when

The plugin only talks to the server of the site your code belongs to, and only for the codes you typed. Codes like `MISK-7Q4F` (one dash) go to Gielinor Events (Supabase project `hehsbytcxwrbjgydvjjv`); codes like `MK-7Q4F-B9` (two dashes) go to the Misklikkers site (Supabase project `obamizcdihsoezzivohg`).

| When | What is sent |
|---|---|
| You connect, and every 5 minutes | Your event code and RSN, to get the list of items and bosses your team still needs |
| You get a drop that is on that list (loot, collection log message, or a pet message) | Event code, RSN, a number from RuneLite that tells accounts apart (`getAccountHash`), the item id and amount, the boss or raid, the game message (collection log and pets), the time, an id for the message, and a screenshot of that moment. If your clan leader turned it on, the screenshot gets a strip underneath with the event, your team, your RSN and the time |
| You kill a boss your team counts kills of | Event code, RSN, the account number, the boss, the time and an id |
| Every 20 seconds during an event (chat messages on) | Event code, RSN and the time of the last message, to get new chat lines |

Drops and kills that are not on your team's list are never sent. Outside an event nothing is sent. The plugin never sends anything about other players. The queue file is `.runelite/plugin-data/gielinor-events/outbox.json` (the plugin's own folder, through RuneLite's Filepath API); the plugin reads or writes no other files.

## For developers

- Java 11, no extra libraries: it uses RuneLite's `OkHttpClient` and `Gson`.
- Files: only the queue, in `getPluginDirectory()` (`internalName = "gielinor-events"`), with RuneLite's `Filepath` API.
- The two servers and their public keys are in `Server.java`.
- Test: open the project in IntelliJ IDEA and run the Gradle task `run` (or `GielinorEventsPluginTest`).
