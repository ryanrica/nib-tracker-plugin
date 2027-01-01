package com.nibtracker;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemVariationMapping;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.ImageUtil;

/**
 * A place the player sent from the website, shown in game. Shortest Path's message for other plugins (Reimagined World Map
 * listens to it too) asks them to plan the way there from where the player stands; without either, a hint arrow points at
 * it. A pin marks it on the world map either way. With both on, each would draw a route of its own, so in game only the
 * one that Reimagined World Map is set to plan with is drawn; its own map still adds Shortest Path's, dashed, whatever
 * is asked here. The website's steps for the way show in a box on the game screen, with an outline round what to click, until
 * the player is past the way in and the boss is in view. A farm run (SentRun) is shown the same way, a stop at a time: at a
 * stop the marks come down and the box stays with what to do there. Client thread only.
 */
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class SentRoute
{
	/* https://github.com/Skretzo/shortest-path/blob/master/docs/Cross-plugin-communication.md */
	private static final String PLANNER = "shortestpath";
	private static final String SHORTEST_PATH = "Shortest Path", REIMAGINED = "Reimagined World Map";
	/* Reimagined World Map's settings: https://github.com/Maiz19/reimagined-world-map */
	private static final String REIMAGINED_GROUP = "hdmapreforged";
	/* What Shortest Path draws of a route: the same page's setting overrides, which last until a clear. */
	private static final List<String> DRAWN = Arrays.asList("drawMap", "drawMinimap", "drawTiles", "showTransportInfo", "showTeleportPulse",
		"showBankPickupInfo", "highlightBankPickupItems", "highlightInventoryItems", "highlightSpellbookSpells");
	/* Close enough to have arrived, in tiles. */
	private static final int ARRIVED = 5;
	/* How close to the way in a door, a boat or a cave that takes them in must be. */
	private static final int BY = 12;
	/* A boss in view this far from the way in was reached another way, such as a teleport that lands inside. */
	private static final int ELSEWHERE = 40;
	/* How many ticks the box says the player is there: about ten seconds. */
	private static final int THERE_FOR = 16;
	/* The Farming level to get into the Farming Guild: https://oldschool.runescape.wiki/w/Farming_Guild */
	private static final int GUILD_LEVEL = 45;
	/* The guild's vault, and the cave Hespori grows in, which is a map of its own: https://oldschool.runescape.wiki/w/Hespori */
	private static final RouteClick VAULT = new RouteClick("Seed vault", "Open", SentRun.VAULT, null);
	private static final RouteClick CAVE = new RouteClick("Cave", "Enter", new WorldPoint(1231, 3728, 0), null);
	private static final int IN_CAVE = 5021;
	private static final int[] POUCH_RUNES = {VarbitID.RUNE_POUCH_TYPE_1, VarbitID.RUNE_POUCH_TYPE_2, VarbitID.RUNE_POUCH_TYPE_3, VarbitID.RUNE_POUCH_TYPE_4, VarbitID.RUNE_POUCH_TYPE_5, VarbitID.RUNE_POUCH_TYPE_6};
	private static final int[] POUCH_AMOUNTS = {VarbitID.RUNE_POUCH_QUANTITY_1, VarbitID.RUNE_POUCH_QUANTITY_2, VarbitID.RUNE_POUCH_QUANTITY_3, VarbitID.RUNE_POUCH_QUANTITY_4, VarbitID.RUNE_POUCH_QUANTITY_5, VarbitID.RUNE_POUCH_QUANTITY_6};

	private final Client client;
	private final EventBus eventBus;
	private final WorldMapPointManager mapPoints;
	private final PluginManager pluginManager;
	private final ConfigManager configManager;
	private final ItemManager itemManager;
	private final RouteOverlay overlay;
	private final RouteClickOverlay clicks;
	private final RouteScreenOverlay screens;
	private final BankOverlay banks;
	private final NibTrackerConfig config;

	private WorldPoint to;
	private RouteSteps steps;
	private SentRun run;
	/* What each part of the run that goes by the bank takes along, and the one for now: null when that isn't known. */
	private List<RunBag> bags = Collections.emptyList();
	private RunBag bag;
	/* The teleport shown for the run's stop, and whether the player was there a tick ago. */
	private RouteSteps.Way way;
	private boolean wasThere;
	private Supplier<List<Routines.Patch>> farm = Collections::emptyList;
	private Supplier<Map<Integer, Map<Integer, Long>>> items = Collections::emptyMap;
	private Supplier<List<Routines.Patch>> every = Collections::emptyList;
	private RouteClick.End end = RouteClick.End.NONE;
	private RouteSteps.Stage stage = RouteSteps.Stage.WALK;
	/* Where the player was a tick ago. */
	private WorldPoint last;
	/* What the website named to click, on the way and at the end. */
	private List<RouteClick> toClick = Collections.emptyList();
	private String arrived;
	private int thereFor;
	private WorldMapPoint pin;
	/* Whether this plugin points the way itself, as no planner is on. */
	private boolean arrow;
	/* Whether Shortest Path was asked not to draw. */
	private boolean quiet;

	/** Where a run looks up the patches, as RuneLite's Time Tracking last saved them, every one there is, and the player's items by container. */
	void patches(Supplier<List<Routines.Patch>> farm, Supplier<List<Routines.Patch>> every, Supplier<Map<Integer, Map<Integer, Long>>> items)
	{
		this.every = every;
		this.farm = farm;
		this.items = items;
	}

	/**
	 * What the run takes along: a pack for each part that goes by the bank, or the squares of its bank tab when the website sent
	 * none. Not for a part that's under way: what has been planted would count as missing.
	 */
	void bring(List<RunBag.Pack> packs, Map<Integer, Integer> cells)
	{
		if (run.begun(Collections.emptyList()) && (packs.isEmpty() || !bags.isEmpty()))
		{
			return;
		}
		Stream<RunBag.Pack> all = packs.isEmpty() ? Stream.of(RunBag.pack(cells, this::itemName)) : packs.stream();
		bags = all.filter(p -> !p.things.isEmpty() && !run.begun(p.parts))
			.map(p -> new RunBag(p, this::itemName, i -> ItemVariationMapping.getVariations(ItemVariationMapping.map(i)))).collect(Collectors.toList());
		int turn = run.turn();
		look();
		afterRun(turn);
	}

	private void look()
	{
		String part = run.part();
		bag = bags.stream().filter(b -> b.parts.isEmpty() || b.parts.contains(part)).findFirst().orElse(null);
		if (bag == null)
		{
			run.bring(Collections.emptyList(), null, null, false);
			return;
		}
		boolean begun = run.begun(bag.parts);
		Map<Integer, Map<Integer, Long>> has = new HashMap<>(items.get());
		has.put(RunBag.POUCH, pouch());
		bag.look(has, begun, farmingLevel() >= GUILD_LEVEL);
		run.bring(bag.missing(), begun ? null : bag.bank(), bag.fetch(), bag.pays());
	}

	/** How many of each rune the rune pouch holds. */
	Map<Integer, Long> pouch()
	{
		EnumComposition runes = client.getEnum(EnumID.RUNEPOUCH_RUNE);
		return IntStream.range(0, POUCH_RUNES.length).filter(i -> client.getVarbitValue(POUCH_RUNES[i]) > 0).boxed()
			.collect(Collectors.toMap(i -> runes.getIntValue(client.getVarbitValue(POUCH_RUNES[i])), i -> (long) client.getVarbitValue(POUCH_AMOUNTS[i]), Long::sum));
	}

	/** The run's stops, for the panel; none without a run. */
	List<SentRun.Row> stops()
	{
		return run == null ? Collections.emptyList() : run.rows();
	}

	/** What the run takes along and where each thing is; none when that isn't known. */
	List<RunBag.Row> bag()
	{
		return bag == null ? Collections.emptyList() : bag.rows();
	}

	/** Shows the way to a place, in place of the last one or a run. True when a map plugin is on to plan the route. */
	boolean show(String name, WorldPoint place, List<RouteSteps.Way> ways, RouteClick.End end)
	{
		noRun();
		return go(name, place, ways, end);
	}

	/** Shows a farm run from the stop it's on, in place of the last place or run. True as for {@link #show}. */
	boolean show(SentRun run)
	{
		noRun();
		this.run = run;
		return goStop();
	}

	private void noRun()
	{
		run = null;
		bag = null;
		bags = Collections.emptyList();
	}

	/** Leaves out the run's stops with nothing to do now. */
	void trim(SentRun run)
	{
		run.trim(farm.get(), now());
	}

	private boolean goStop()
	{
		SentRun.Stop s = run.stop();
		way = run.way(here());
		return go(s.name, s.place, way == null ? Collections.emptyList() : Collections.singletonList(way), RouteClick.End.NONE);
	}

	private boolean go(String name, WorldPoint place, List<RouteSteps.Way> ways, RouteClick.End end)
	{
		unmark();
		to = place;
		thereFor = 0;
		this.end = end;
		stage = RouteSteps.Stage.WALK;
		last = null;
		toClick = Stream.concat(ways.stream().flatMap(w -> w.clicks.stream()), end.clicks.stream()).distinct().collect(Collectors.toList());
		pin = WorldMapPoint.builder()
			.worldPoint(place)
			.image(pinImage())
			.name(name)
			.tooltip(name)
			.snapToEdge(true)
			.jumpOnClick(true)
			.build();
		mapPoints.add(pin);
		boolean shortest = on(SHORTEST_PATH), reimagined = on(REIMAGINED);
		arrow = !shortest && !reimagined;
		point();
		hush();
		quiet = shortest && reimagined && reimaginedPlans();
		Map<String, Object> ask = new HashMap<>();
		ask.put("target", place);
		if (quiet)
		{
			ask.put("config", DRAWN.stream().collect(Collectors.toMap(k -> k, k -> false)));
		}
		eventBus.post(new PluginMessage(PLANNER, "path", ask));
		steps = new RouteSteps(name, place, ways, end.clicks, arrow ? "Follow the yellow arrow, or the pin on your world map." : "Follow the route your map plugin draws.");
		steps.picked = run != null;
		box();
		return !arrow;
	}

	/** True on the tick the player arrives: the marks come down, and the box says so for a while. */
	boolean tick()
	{
		if (to == null)
		{
			if (thereFor > 0 && --thereFor == 0)
			{
				hide();
			}
			return false;
		}
		WorldPoint me = here(), was = last;
		last = me;
		if (run != null)
		{
			int turn = run.turn();
			look();
			run.tick(me, was, farm.get(), now());
			return afterRun(turn);
		}
		boolean atWayIn = me != null && me.distanceTo(to) <= ARRIVED;
		if (atWayIn)
		{
			stage = RouteSteps.Stage.WAY_IN;
			hush();
		}
		else if (me != null && stage == RouteSteps.Stage.WAY_IN && !end.clicks.isEmpty() && RouteSteps.jumped(was, me) && was.distanceTo(to) <= BY)
		{
			stage = RouteSteps.Stage.INSIDE;
			marksDown();
		}
		if (me != null && arrived(me, atWayIn))
		{
			boolean boss = end != RouteClick.End.NONE;
			String next = boss ? null : steps.last(), at = (boss ? "You're at " : "You're there: ") + steps.name;
			arrived = at + "." + (next == null ? "" : " " + next);
			unmark();
			over(at, next);
			return true;
		}
		if (stage != RouteSteps.Stage.INSIDE)
		{
			point();
		}
		box();
		return false;
	}

	/* Says so on the game screen for a while. */
	private void over(String text, String next)
	{
		if (config.routeSteps())
		{
			there(text, next);
			thereFor = THERE_FOR;
		}
	}

	/** Goes on to the run's next stop, whatever is left at this one. True when that was the last. */
	boolean nextStop()
	{
		if (run == null)
		{
			return false;
		}
		int turn = run.turn();
		run.skip();
		return afterRun(turn);
	}

	private boolean afterRun(int was)
	{
		if (run.over())
		{
			arrived = run.name + " done.";
			noRun();
			clearPath(); // a run can end before the player gets to its last stop
			unmark();
			over(arrived, null);
			return true;
		}
		if (run.turn() != was)
		{
			look(); // the next part has a bag of its own
		}
		boolean there = run.there(), left = wasThere && !there;
		wasThere = there;
		if (run.turn() != was || left || !there && run.way(here()) != way)
		{
			goStop();
			last = here();
			if (!there)
			{
				return false;
			}
		}
		if (there)
		{
			hush();
			marksDown();
		}
		else
		{
			point();
		}
		box();
		return false;
	}

	/**
	 * A place without a way in is reached at its tile. A boss is reached when it's in view, past the way in if it has one; where
	 * it only comes out later, going in is enough.
	 */
	private boolean arrived(WorldPoint me, boolean atWayIn)
	{
		if (end.clicks.isEmpty())
		{
			return end.bosses.isEmpty() ? atWayIn : seen(end.bosses) != null;
		}
		if (end.bosses.isEmpty())
		{
			return stage == RouteSteps.Stage.INSIDE;
		}
		boolean past = stage != RouteSteps.Stage.WALK || me.distanceTo2D(to) > ELSEWHERE;
		WorldPoint boss = past && !atWayIn ? seen(end.bosses) : null;
		/* Seen over the last thing to climb or open isn't there yet: the player has to be nearer than that is. */
		return boss != null && me.distanceTo2D(boss) < end.clicks.get(end.clicks.size() - 1).at.distanceTo2D(boss);
	}

	/** How far along the way or the run the player is, or null with neither. */
	RouteProgress progress()
	{
		return to == null ? null : progress(lines());
	}

	private RouteProgress progress(List<RouteSteps.Line> lines)
	{
		return run == null ? RouteProgress.route(steps.name, lines) : run.progress(lines);
	}

	private List<RouteSteps.Line> lines()
	{
		List<RouteSteps.Line> way = steps.lines(here(), carried(), stage);
		return run == null ? way : run.lines(way);
	}

	/** What to say in the chat, once tick() has said the player arrived. */
	String arrived()
	{
		return arrived;
	}

	void clear()
	{
		noRun();
		thereFor = 0;
		hide();
		if (to != null)
		{
			unmark();
			clearPath();
		}
	}

	/* A planner clears its own path on arrival, but not what it was asked not to draw. */
	private void hush()
	{
		if (quiet)
		{
			clearPath();
		}
	}

	private void clearPath()
	{
		quiet = false;
		eventBus.post(new PluginMessage(PLANNER, "clear"));
	}

	/* The steps on the game screen, unless the player turned them off. */
	private void box()
	{
		List<RouteSteps.Line> lines = lines();
		outline(!config.routeOutline() ? Collections.emptyList() : run == null ? toClick : atStop());
		if (!config.routeSteps())
		{
			hide();
			return;
		}
		box(progress(lines), stage == RouteSteps.Stage.WALK ? steps.left(here()) : "Nearly there", lines, run == null ? "" : run.after());
	}

	/* What to click for the run now: on the way, then the patches of the first thing left to do at the stop, or the seed vault. */
	private List<RouteClick> atStop()
	{
		String[] todo = run.todo();
		if (todo == null)
		{
			return run.stop().place == SentRun.VAULT ? with(VAULT) : toClick;
		}
		if (todo[1].equals(FarmPlan.HESPORI) && !inCave())
		{
			return with(CAVE);
		}
		Set<String> done = farm.get().stream().filter(p -> SentRun.done(p, now())).map(Routines.Patch::id).collect(Collectors.toSet());
		return with(every.get().stream().filter(p -> SentRun.of(todo, p) && !done.contains(p.id()))
			.map(p -> new RouteClick("", "", inCave() ? null : run.stop().place, null, null, p.var)).toArray(RouteClick[]::new));
	}

	private List<RouteClick> with(RouteClick... at)
	{
		return Stream.concat(run.there() ? Stream.empty() : toClick.stream(), Stream.of(at)).collect(Collectors.toList());
	}

	void box(RouteProgress at, String left, List<RouteSteps.Line> lines, String after)
	{
		overlay.show(at, left, lines, after);
	}

	void hide()
	{
		overlay.hide();
	}

	void there(String text, String next)
	{
		overlay.there(text, next);
	}

	/**
	 * Outlines what to click, or nothing, in the game's own menus and tabs what to pick there, and in the bank and the seed vault
	 * what to take. While the bank comes first no teleport is pointed out: many are worn, which looks like being told to take them off.
	 */
	void outline(List<RouteClick> what)
	{
		clicks.look(what);
		boolean on = steps != null && config.routeOutline();
		screens.look(on && (run == null || !run.banking()) ? steps.use : null, what, on && run != null ? run::plants : i -> false);
		banks.look(on ? bag() : Collections.emptyList());
	}

	/** Where one of these bosses is, or null when none is in view. */
	WorldPoint seen(Collection<String> npcs)
	{
		return clicks.seen(npcs);
	}

	/* The arrow is shared with the game (one at a time), so it's only set when there is none. */
	private void point()
	{
		if (arrow && !client.hasHintArrow())
		{
			client.setHintArrow(to);
		}
	}

	private void unmark()
	{
		if (to == null)
		{
			return;
		}
		marksDown();
		hide();
		steps = null;
		outline(Collections.emptyList());
		to = null;
	}

	/* The pin and the arrow, which are at the way in. */
	private void marksDown()
	{
		if (pin != null)
		{
			mapPoints.remove(pin);
			pin = null;
		}
		if (arrow && client.hasHintArrow() && to.equals(client.getHintArrowPoint()))
		{
			client.clearHintArrow();
		}
		arrow = false;
	}

	long now()
	{
		return System.currentTimeMillis();
	}

	/** Asks another plugin for something; it takes no notice if it isn't there. */
	void tell(String plugin, String what, Map<String, Object> data)
	{
		eventBus.post(new PluginMessage(plugin, what, data));
	}

	boolean on(String plugin)
	{
		return pluginManager.getPlugins().stream().anyMatch(p -> plugin.equals(p.getName()) && pluginManager.isPluginEnabled(p));
	}

	/** Whether Reimagined World Map plans routes itself (its default) and follows the ones other plugins ask for (also on by default). */
	private boolean reimaginedPlans()
	{
		return !"SHORTEST_PATH".equals(setting("routePlanner")) && !"false".equals(setting("routeFollowPlugins"));
	}

	String setting(String key)
	{
		return configManager.getConfiguration(REIMAGINED_GROUP, key);
	}

	/** Where the player is, on the main map even inside an instance, and by its entrance in Hespori's cave; null before they're in the world. */
	WorldPoint here()
	{
		Player me = client.getLocalPlayer();
		return me == null ? null : inCave() ? CAVE.at : WorldPoint.fromLocalInstance(client, me.getLocalLocation());
	}

	boolean inCave()
	{
		return WorldPoint.fromLocalInstance(client, client.getLocalPlayer().getLocalLocation()).getRegionID() == IN_CAVE;
	}

	/** The names of what the player holds and wears. */
	Collection<String> carried()
	{
		return Stream.of(InventoryID.INV, InventoryID.WORN)
			.map(client::getItemContainer)
			.filter(Objects::nonNull)
			.flatMap(c -> Arrays.stream(c.getItems()))
			.filter(i -> i.getId() > 0)
			.map(i -> itemName(i.getId()))
			.collect(Collectors.toSet());
	}

	int farmingLevel()
	{
		return client.getRealSkillLevel(Skill.FARMING);
	}

	String itemName(int id)
	{
		return itemManager.getItemComposition(id).getMembersName();
	}

	private static BufferedImage pinImage()
	{
		return ImageUtil.resizeImage(ImageUtil.loadImageResource(SentRoute.class, "goals_icon.png"), 20, 20, true);
	}
}
