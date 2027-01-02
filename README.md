# Nib Tracker

[![Build](https://github.com/ryanrica/nib-tracker-plugin/actions/workflows/build.yml/badge.svg)](https://github.com/ryanrica/nib-tracker-plugin/actions/workflows/build.yml)

Syncs your own Old School RuneScape progress to your [Nib Tracker](https://nibtracker.com) planner, so goals,
points, slayer, farming, pet luck and bingo tiles update without typing anything in.

## Setup

1. In Nib Tracker, open **Account > RuneLite plugin** and click **Create plugin key**. One key covers all your characters.
2. In RuneLite, open the Nib Tracker plugin settings, paste the key into **Plugin key**, and turn on **Sync to Nib Tracker**.
3. Log in. You'll see "Nib Tracker is syncing <name> to <planner character>." in chat.

League and Deadman profiles are kept apart from your main: the first time you log in to one, Nib Tracker asks which
planner character it should sync into (or makes a new one).

## Goals in game

Click the Nib Tracker logo on RuneLite's sidebar. The first page says what to do next for the character you're logged in on:

- **Four numbers**: patches ready, daily tasks due, how far along your goals are, and your bingo board. Click one to open its
  page, and the arrow by a page's name to come back.
- **One bright card**: the route or farm run you're on, with the step to do now. With neither, it's the step you're on in a
  path you follow, else the farm run that's ready, or your daily tasks. On a farm run sent from the website, what you still
  have to bring and where it is, and every stop with the ones you've done, are under it.
- **Farm runs**: your patches as the runs they're done in (herbs with the allotments and flowers beside them, trees, bird
  houses...), ready ones first and then the soonest. Click one to see its places under it, in the order to do them. **Choose**
  picks which runs show here (or open one and press **Hide run**), and the number at the top counts only those.
- **Start run** shows the way, stop by stop, leaving out what's still growing. **Set up a run** puts any patches together as one
  run: only three herbs, or trees and bird houses. It gets one route: saplings and bird houses go first, as they take the most
  room in your bag, and places close together are done one after the other. The runs you save on the website are listed too, and
  starting one also makes its gear a bank tab.
- **Working on**: the goals you last got further with, latest first. Your current Slayer task is one of them.

While the mouse is over the panel nothing changes places, so a click never lands on something that just moved in.

**Goals** lists them all, with a button for each kind along the top: favourites, skills, quests and achievement diaries,
bosses, collection log and combat achievements. Quests can be narrowed by whether you've started them, and diaries and combat
achievements by tier. Each goal shows what's left ("88,113 XP left", "288 kills left") over a bar that turns green when it's
done, and finished goals sit under Completed at the bottom. Goals made of parts are folded into one row: "Base 80 in every
skill" shows your overall progress, and "Show parts" opens each skill under it. Hover over a goal, or reach it with Tab, to see
its ★ (favourite) and ▣ (show on the game screen); Enter opens it and Shift+F10 opens its menu.

**Daily tasks** lists the ones you've switched on in Nib Tracker, due ones first, then how long until each resets. Right-click
one to mark it done. **Farming** opens on your farm runs, made here or on the website: each opens to a card per place, in
order, with the teleport to use there and what's ready. **Set up a run** makes a new one: press the kinds of patch you want,
take out any places, and save. Set a run up on the website to bring your gear with it. **Patches** lists your patches and bird
houses by region, soonest first, with a picture for each kind to see only those, where they are and the teleport to use. A
patch's ★ opens everything it can be added to: your favourites, the game screen and each of your runs. Farm timers come from
RuneLite's Time Tracking plugin, which knows a patch once you've been near it; a run can have the others in it too.
Both can be turned off under **Goals** in the plugin settings, where **Teleports to skip** (Book of the dead, say, when it's out
of charges) makes each stop use its next best teleport instead.

**Bingo** shows each live board (3x3 to 5x5) from your Nib Tracker groups as a small grid of its tiles' pictures: done tiles
are outlined with a tick, the rest dimmed. Hover over a tile for what it asks; click to open that board in Nib Tracker.

**Favourites** (the ★ on the Goals page) gathers everything you've starred, on any page. Drag a section's heading onto another
to move it there, or right-click a heading for Move up, Move down and Reset order. **Farming favourites** in the settings shows
your favourite patches in run order (the default) or by kind.

### On the game screen

To keep an eye on something while you play, right-click it in the panel and choose **Show on game screen**: a goal, a daily
task, a patch or a whole kind of patch. **On-screen style** in the settings picks how it looks:

- **Compact** (the default): a small square each, its picture over a number, such as kills left, patches ready, or how many of a
  daily item you can claim.
- **Detailed**: a slim line each, with its name, its number and a progress bar.
- **Classic**: its picture with a word or two beside it, such as Due or 3 ready.

A route or a farm run follows the same setting: the step to do now on one line, or (Detailed) that with the place, what comes after and how
far along you are. Hover over anything for the rest. Finished goals, and daily tasks once they're done, leave the screen by
themselves. Hold Alt to move it, and pick the size in the settings. Favourite patches show as one for each
kind, such as herbs, once they're ready; **Farm timers on screen** in the settings shows the ones still growing too. When every patch of a
run is ready again you get one notification. Right-click something in the panel again to take it off.

Finished daily tasks get the same pop-up and chat message as goals.

Click a goal to see more:

- **Skill and XP goals** open that skill's setup page in Nib Tracker. Slayer opens the gear plan for your current task's
  monster (or the Slayer page if there's no task), and Farming opens the Farm page.
- **Kill counts, items and collection log slots** open the boss plan for the boss that drops them; an item no boss
  drops opens its OSRS Wiki page.
- **Combat achievements** open the boss plan, or the task's wiki page when it isn't for a boss the planner covers.

Each of those pages in Nib Tracker has a section listing your goals for it, with what to do and how far along you are.
Goals the plugin can't measure itself show a line from Nib Tracker on what they are (a combat achievement's task, say).
- **Quests** open the wiki quick guide, and **achievement diaries** the wiki diary page.

If Nib Tracker is already open in your browser, that tab switches to the page instead of a new one staying open.
Skill, XP, base level, kill count, collection log, quest and item goals update as you play; other goals show the
progress Nib Tracker last worked out.

When a goal completes, the game's pop-up (the one new collection log slots use) says so, and a chat line says how many
points it earns. Turn either off under **Goals** in the plugin settings. New goals show up a few seconds after Nib Tracker
saves them, or within a couple of minutes if you're idle.

The goals come from Nib Tracker as plain data (goal type and parameters). The plugin works out progress with its own
code for the goal types it knows; nothing it receives is run.

## Routes and bank tags from the website

Turn on **Routes and bank tags from the website** in the plugin settings (it's off to begin with, and needs **Sync to Nib
Tracker** on). Then press **Send to RuneLite** in Nib Tracker and click back into RuneLite:

- **A place** shows as a box on the game screen, "The way to Vorkath": how far it is, the teleport to use (the first of the
  website's that you carry, or the ones to choose from) and what to do from there. The step you're on stands out, and
  the ones behind you fade. Alt-drag moves the box, Shift and right-click clears it, and **Route steps on screen** turns it off. The place also gets a pin on your world map. If you have
  [Shortest Path](https://github.com/Skretzo/shortest-path) or
  [Reimagined World Map](https://github.com/Maiz19/reimagined-world-map) on, it plans the route from where you
  stand; without either, the game's hint arrow points at the place. Keep only one of the two on: with both, Reimagined
  World Map's own map also shows Shortest Path's route as a dashed line, and it asks you in the chat to pick one. When you
  get close, who or what to click is outlined, with the option to pick over it: Torfinn and his Ungael, a cave, a ladder. The
  plugin never clicks for you or changes your menus, and **Outline what to click** turns it off. The box stays until you're past
  the way in and the boss is in view (or just inside, for raids and wave fights), then turns green and says "You're at
  Vorkath". Everything is gone after that: a route ends at the way in to a boss, never inside the fight.
- **A farm run** shows its stops one at a time in the same box: "Catherby, 1 of 6 done", the teleport and the way to the patch, then
  what to pick and plant there and which stop comes next. It goes on by itself once every patch there is growing again (from
  RuneLite's own Time Tracking plugin, so keep that on). It follows where you are: go near any stop of the run and that's the
  one to do, and a place you leave with something undone, such as the last bird house, comes round again until it's done or you
  press **Next stop**. What to click next is outlined: the teleport in your bag and its option, the magic mushtree and the place in its
  menu, each bird house, the seed vault and the way in to Hespori. What's in your bank or the Farming Guild's seed vault comes first, so you don't set off without your saplings.
  In the bank and the vault, each thing still to take is filled in gold with how many, what you have with you gets a tick, and what you don't own is red.
  The runes sit under the bag, those for your rune pouch apart from those that don't fit in it, with the teleports they are for beside them; a worn tome or elemental staff and runes of two elements count for the runes they give. A rake, a seed dibber and the gardeners' payment are only reminders, under the gear.
  When you sent several runs in one, such as herbs and then trees, the box names and counts the one you're on, and the chat says when the next one starts.
  Shift and right-click the box for **Next stop** or **Clear**. A restart of RuneLite within half an hour of sending carries on where you were.
- **A gear setup** becomes a tag tab in your bank, through RuneLite's own **Bank Tags** plugin, and opens the next time your
  bank is open. It has the boss's name, with its pet as the picture. **Bank tag tabs** picks between one tab that each new
  setup replaces and a tab for each boss. They're ordinary tag tabs: change, rename or delete them as you like. Your other
  tabs aren't touched: if you already have one called "vorkath", ours is "vorkath nib".
  RuneLite shows the same tag tabs on every account, so the plugin lists only the ones you sent while playing the account you're
  on. The others are back when you log in to theirs, and all of them if you turn the plugin off.
- **A path to a goal**, such as Desert Treasure II with everything it takes, shows one step at a time on the panel's first page:
  a quest, a level, a diary or an item, with what to do. **Show the way** leads to where a quest starts, and **Guide** opens the item in Not
  Enough Runes if you have that plugin, and otherwise a page. When a step is done, the next one takes its place, and an item counts once you've
  opened your bank. With Quest Helper on, its own steps open as you start a quest. Each character keeps its own path.
- **Your whole bank**, laid out on the website, becomes a few tag tabs in the same way, such as "most used", "gear" and
  "supplies", and opens on the first. Sending it again replaces those tabs only. Tag tabs never move anything in your real bank.

The panel's first page shows what you sent, with **Clear** for the route or farm run and **Show in bank** for the setup and
the bank. The round arrow at the top looks for something you just sent.

## What is sent

Only your own character's data, and only while **Sync to Nib Tracker** is on. Each group can be turned off under
**What to send**:

- **Loot** you receive (source, items, quantities, GE prices)
- **Kill counts**, boss times, clue completions, from game chat, and each boss trip once it's over: its kills, the items
  that went down and up in your inventory and gear, damage taken, and your HP and prayer at the end; and for each kill,
  from your own hits on the boss, how long the fight lasted, the ticks you weren't attacking, the damage you dealt and what
  the boss healed (all sent after the trip; nothing is shown during a fight)
- **Collection log**: new slots and pets from chat, and each collection log page you open
- **Levels and XP**: level ups and your skill levels and XP
- **XP gains**: XP gained per skill, about once a minute while you train
- **Quests, diaries and tasks**: quest, achievement diary and combat achievement progress, league tasks, points and relics,
  and the other game values (varbits and varps) of your own that Nib Tracker lists, such as unlocks
- **Play sessions and deaths**: when you log in and out, and the area you die in
- **Slayer**: your task, its progress, points and streak
- **Bank and gear**: bank (with its tabs), seed vault, potion storage, worn equipment, inventory, and other storage of
  yours that Nib Tracker asks for (looting bag, seed box, tackle box, huntsman's kit, group storage, boat cargo holds), when they change,
  and how many charges a tome holds when you check or charge it
- **Grand Exchange**: offers placed, filled, cancelled and collected
- **Farming timers**: patches and bird houses, as RuneLite's Time Tracking plugin records them
- **Bingo screenshots** (off unless you turn it on): when you get an item that's on one of your groups' live bingo drop
  tiles, a picture of the game screen (everything visible, chat included) is attached to the tile as proof

Every batch also says who you are: your name, which game mode you're on (normal, a league, Deadman), and a one-way id
made from your account hash, so name changes and league profiles are kept apart.

With **Routes and bank tags from the website** on, the plugin also asks Nib Tracker for what you sent: when the answer to
something it sent anyway says a send is waiting, when you click into RuneLite (at most once every 10 seconds), log in, switch
this on or press **Check now**, and when you move the mouse or type again after a break and Nib Tracker has answered nothing
for over a minute. That request holds your plugin key, which character is playing (so gear for one doesn't land in another's
bank) and which sends it already has, and nothing about where it is.

It goes to Nib Tracker's site (nibtracker.com), screenshots included, linked to your
Nib Tracker account by the plugin key. Revoke the key on the Account page at any time. See Nib Tracker's
[privacy policy](https://nibtracker.com/privacy) and [terms](https://nibtracker.com/terms).

## What it receives

Plain data only: what the panel shows (your goals, daily tasks, farm run order and bingo boards), which of the
sources above the server wants, a short notice when there's one (picked from a fixed list in the plugin), and a list of
your own game values and storage to report as they change (under the switches above), and, if you turn it on, the last
place, gear setup, bank layout and path you sent from the website (names with map coordinates or item ids). Game messages are only read with
the patterns built into the plugin. The plugin never downloads or runs code. Clicking a goal opens a page in your web browser (Nib Tracker or the OSRS Wiki); nothing opens on its own.

This plugin submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers.

## Development

Needs Java 11 or newer.

```
./gradlew test    # unit tests (chat parsing, goal progress)
./gradlew run     # starts RuneLite with the plugin loaded, in developer mode
```

To log in to the development client with a Jagex account, follow
[Using Jagex Accounts](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts).

The plugin talks to Nib Tracker's plugin API (v1) on nibtracker.com; the web app's source isn't public. The rule that
matters most: the plugin only reports facts, and the server decides what they mean. What it reads, and the game messages
it reads them from, are fixed in the plugin: changing them takes a plugin update.

## Help

Open an issue on this repository, or message theryy on Discord.

## Credit

Created using intellectual property belonging to Jagex Limited under the terms of Jagex's Fan Content Policy. This content is
not endorsed by or affiliated with Jagex.

Nib Tracker never asks for your RuneScape password.
