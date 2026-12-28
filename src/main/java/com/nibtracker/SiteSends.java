package com.nibtracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.FocusChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.Text;

/**
 * What the player pressed "Send to RuneLite" on in Nib Tracker: a place to travel to, a farm run, a gear setup for
 * the bank or a whole bank laid out in tabs. Off unless the player turns it on. The website says that something is waiting in
 * the replies the plugin gets anyway; only then, or when the player comes back to RuneLite, logs in or presses Check now, does
 * it ask, never on a timer. It sends the plugin key, who is playing and the ids it already has. Client thread, apart from where
 * noted.
 */
@Slf4j
@Singleton
@RequiredArgsConstructor(onConstructor_ = @Inject)
class SiteSends
{
	private static final long GAP_MS = 10_000;
	/* A move of the mouse asks only when the website has said nothing for this long: more than the minute between batches of XP,
	   so training costs it nothing. */
	private static final long QUIET_MS = 75_000;
	/* Client ticks (20 ms) without a mouse move or key that count as having been away: five seconds. */
	private static final int AWAY = 250;
	private static final String ROUTE = "route", SETUP = "setup", BANK = "bank", RUN = "run";
	private static final int MAX_NAME = 80;
	private static final int MAX_TAB = 40;
	private static final int MAX_STEP = 160;
	private static final int MAX_WAYS = 3;
	private static final int MAX_STEPS = 12;
	private static final int MAX_CLICKS = 3;
	private static final int MAX_BOSSES = 4;
	private static final int MAX_ITEMS = 80;
	/* The bank's cells a setup may fill, eight to a row. */
	private static final int MAX_CELL = 399;
	/* And a tab of a whole bank, of so many tabs. */
	private static final int MAX_BANK_CELLS = 1_200;
	private static final int MAX_BANK_TABS = 8;
	private static final int MAX_STOPS = 40, MAX_JOBS = 14, MAX_JOB = 120, MAX_PATCHES = 14;
	private static final String GET_PLANNER = " to walk, add Shortest Path or Reimagined World Map from the Plugin Hub.";
	private static final String GET_TABS = ". Turn on RuneLite's Bank Tags plugin to see ";

	/** One thing sent, checked: a route has a place, a setup has its cells (bank cell to item id), a bank has its tabs, a run its stops. */
	@RequiredArgsConstructor
	static final class Send
	{
		final String kind;
		final String id;
		final String name;
		WorldPoint place;
		/* The website's teleports and steps to a place. */
		List<RouteSteps.Way> ways;
		/* What to click at the place, and the boss to look for. */
		RouteClick.End end = RouteClick.End.NONE;
		final Map<Integer, Integer> cells = new LinkedHashMap<>();
		/* What to call a setup's tab, and the item to draw on it (0 for the weapon). */
		String tab;
		int icon;
		List<SentSetup.Tab> tabs;
		SentRun run;
		/* The run has every stop saved for it, also those with nothing to do now. */
		boolean whole;
	}

	/** What the panel shows: the names of what's held (null when none) and a note about the last check. */
	@ToString
	@RequiredArgsConstructor
	static final class Shown
	{
		final String route;
		final String setup;
		final String bank;
		final String note;
		/* How far along the route or the run they are, or null with neither. */
		final RouteProgress progress;
		/* A farm run's stops, and what to bring on it. */
		final List<SentRun.Row> stops;
		final List<RunBag.Row> bag;
		/* Whether what the website sends is on; a run can be started without it. */
		boolean on = true;
	}

	private final NibTrackerApi api;
	private final NibTrackerConfig config;
	private final ScheduledExecutorService executor;
	private final SentRoute route;
	private final SentSetup setup;

	@Inject
	private ClientThread clientThread;

	/* The character playing, as the plugin names it to the website, or null. */
	private Supplier<JsonObject> who = () -> null;
	private Consumer<String> say = msg -> { };
	private Consumer<Shown> panel = shown -> { };

	/* The key this was switched on with, or null while it's off: a change starts it afresh. */
	private String onWith;
	private long askedAt;
	private boolean asking;
	/* A saved run to start once the answer being waited for is in, or null. */
	private String startNext;
	/* When the website last said whether something was waiting. */
	private long heardAt;
	private boolean away;
	private boolean back;
	private ScheduledFuture<?> later;
	/* The last id of each kind, so the server doesn't send it again. */
	private final Map<String, String> have = new LinkedHashMap<>();
	private String routeName;
	/* The farm run being shown, in place of a route. */
	private SentRun run;
	private String setupName;
	private String bankName;
	private String note = "";
	/* As the panel last showed it. */
	private RouteProgress progress;
	private List<SentRun.Row> stops = Collections.emptyList();
	private List<RunBag.Row> bag = Collections.emptyList();

	/** {@code panel} gets what to show, or null for nothing with the switch off. */
	void start(Supplier<JsonObject> who, Consumer<String> say, Consumer<Shown> panel)
	{
		this.who = who;
		this.say = msg -> say.accept("Nib Tracker: " + msg);
		this.panel = panel;
		onWith = key();
		askedAt = 0;
		heardAt = 0;
		away = false;
		back = false;
		asking = false;
		setup.start();
		haveTabs();
		show();
	}

	void stop()
	{
		forget();
		setup.stop();
		onWith = null;
	}

	/** What's kept as tabs from another day. */
	private void haveTabs()
	{
		if (!config.sentSetup().isEmpty())
		{
			have.put(SETUP, config.sentSetup());
		}
		if (!config.sentBank().isEmpty())
		{
			have.put(BANK, config.sentBank());
		}
	}

	/** One of the plugin's settings changed. */
	void settingsChanged()
	{
		String key = key();
		if (Objects.equals(key, onWith))
		{
			return;
		}
		forget();
		haveTabs();
		onWith = key;
		show();
		ask(true);
	}

	@Subscribe
	public void onFocusChanged(FocusChanged e)
	{
		if (e.isFocused())
		{
			onClient(() -> ask(false));
		}
	}

	/** Any thread. A reply to something else the plugin sent: it says whether a send is waiting. */
	void heard(JsonObject reply)
	{
		if (reply != null && reply.has("waiting") && reply.get("waiting").isJsonPrimitive())
		{
			boolean waiting = reply.get("waiting").getAsBoolean();
			onClient(() -> heard(waiting));
		}
	}

	private void heard(boolean waiting)
	{
		heardAt = now();
		back = false;
		if (waiting)
		{
			fetch(false, null);
		}
	}

	void login()
	{
		if (setup.login())
		{
			setupName = null;
			bankName = null;
			show();
		}
		ask(false);
	}

	/**
	 * {@code idle} is how many client ticks ago the mouse last moved or a key was pressed. Moving again after a while asks too,
	 * unless the website has just answered: over a remote desktop RuneLite keeps the focus while the player is on the website,
	 * so no focus change comes.
	 */
	void tick(int idle)
	{
		if (idle >= AWAY)
		{
			away = true;
		}
		else if (away)
		{
			away = false;
			back = true;
		}
		if (back && now() - Math.max(askedAt, heardAt) >= QUIET_MS)
		{
			fetch(false, null);
		}
		if (route.tick())
		{
			routeOver();
		}
		keepRun();
		if (routeName != null && !(Objects.equals(route.progress(), progress) && route.stops().equals(stops) && route.bag().equals(bag)))
		{
			show();
		}
	}

	private void routeOver()
	{
		say.accept(route.arrived());
		routeName = null;
		show();
	}

	/* A run's stops as they get done. One started here isn't kept: starting it again leaves out what's done. */
	private void keepRun()
	{
		if (run != null && !run.id.isEmpty() && !run.saved().equals(config.sentRun()))
		{
			config.sentRun(run.saved());
		}
		String partDone = run == null ? null : run.partDone();
		if (partDone != null)
		{
			say.accept(partDone);
		}
		if (run != null && run.over())
		{
			run = null;
		}
	}

	private void endRun()
	{
		if (run != null)
		{
			run.end();
			keepRun();
		}
	}

	/** Next stop on the box. */
	void nextStop()
	{
		if (route.nextStop())
		{
			routeOver();
		}
		keepRun();
	}

	/** Starts a farm run: one saved on the website from there, which has its gear, and otherwise as planned here. */
	void startRun(PatchGroups.Group g, Function<PatchGroups.Group, SentRun> plan)
	{
		if (who.get() == null || g.saved && onWith != null)
		{
			check(g.key);
			return;
		}
		note = "";
		endRun();
		begin(plan.apply(g), true);
		show();
	}

	/** The panel's Check now, or Start on {@code run}, one saved on the website. */
	void check(String run)
	{
		if (who.get() == null)
		{
			note = "Log in first";
			show();
			return;
		}
		fetch(true, run);
	}

	void clearRoute()
	{
		endRun();
		route.clear();
		routeName = null;
		show();
	}

	/** The key to ask with, or null when the player hasn't turned this on. */
	private String key()
	{
		String key = config.pluginKey().trim();
		return config.siteSends() && config.syncEnabled() && !key.isEmpty() ? key : null;
	}

	private void ask(boolean pressed)
	{
		long wait = askedAt + GAP_MS - now();
		if (!pressed && wait > 0 && key() != null && !asking && who.get() != null)
		{
			if (later == null || later.isDone())
			{
				later = executor.schedule(() -> onClient(() -> ask(false)), wait, TimeUnit.MILLISECONDS);
			}
			return;
		}
		fetch(pressed, null);
	}

	private void fetch(boolean pressed, String run)
	{
		back = false;
		String key = key();
		if (key == null || asking || who.get() == null)
		{
			startNext = asking && run != null ? run : startNext;
			return;
		}
		cancelLater();
		askedAt = now();
		asking = true;
		api.sent(key, who.get(), new ArrayList<>(have.values()), run, r -> onClient(() -> {
			asking = false;
			apply(r, pressed);
			String next = startNext;
			startNext = null;
			if (next != null)
			{
				fetch(true, next);
			}
		}));
	}

	void apply(JsonObject reply, boolean pressed)
	{
		if (key() == null)
		{
			return;
		}
		if (reply == null)
		{
			note = "Website not reached";
		}
		else if (!reply.has("ok") || !reply.get("ok").getAsBoolean())
		{
			note = reply.has("error") && "bad_key".equals(reply.get("error").getAsString()) ? "Check your plugin key" : "Website not reached";
		}
		else
		{
			List<Send> sends = parse(reply);
			note = sends.isEmpty() && pressed ? "Nothing new" : "";
			sends.forEach(this::take);
			if (run != null && !sends.isEmpty())
			{
				route.bring(setup.cells(run.name));
			}
		}
		show();
	}

	private void take(Send s)
	{
		have.put(s.kind, s.id);
		switch (s.kind)
		{
			case ROUTE:
				endRun();
				routeName = s.name;
				say.accept(route.show(s.name, s.place, s.ways, s.end)
					? "showing the way to " + s.name + "."
					: s.name + " is marked on your world map. For a route" + GET_PLANNER);
				break;
			case RUN:
				endRun();
				begin(s.run, !s.run.resume(config.sentRun()) && s.whole);
				break;
			case SETUP:
				setupName = s.name;
				config.sentSetup(s.id);
				say.accept(setup.show(s.tab, s.icon, s.cells)
					? "\"" + s.name + "\" is in your bank as the tag tab \"" + setup.tab() + "\"."
					: "\"" + s.name + "\" is saved as the bank tag tab \"" + setup.tab() + "\"" + GET_TABS + "it.");
				break;
			case BANK:
				config.sentBank(s.id);
				boolean shown = setup.showBank(s.tabs);
				bankName = setup.bankTabs() == 1 ? "1 tag tab" : setup.bankTabs() + " tag tabs";
				say.accept("your bank is laid out in " + bankName + (shown ? "." : GET_TABS + "them."));
				break;
		}
	}

	/* fresh: every stop is on it, also those with nothing to do now. */
	private void begin(SentRun next, boolean fresh)
	{
		if (fresh)
		{
			route.trim(next);
			if (next.over())
			{
				say.accept(next.name + " has nothing to do yet: it's all still growing.");
			}
		}
		if (next.over())
		{
			return;
		}
		run = next;
		routeName = next.name;
		boolean planned = route.show(run);
		say.accept(next.name + ", " + run.count() + ". Next: " + run.stop().name + "." + (planned ? "" : " For a path" + GET_PLANNER));
	}

	private void forget()
	{
		cancelLater();
		startNext = null;
		have.clear();
		route.clear();
		run = null;
		setup.clear();
		routeName = null;
		setupName = null;
		bankName = null;
		note = "";
	}

	private void cancelLater()
	{
		if (later != null)
		{
			later.cancel(false);
			later = null;
		}
	}

	private void show()
	{
		progress = routeName == null ? null : route.progress();
		stops = route.stops();
		bag = route.bag();
		Shown shown = new Shown(routeName, setupName, bankName, note, progress, stops, bag);
		shown.on = onWith != null;
		panel.accept(shown.on || routeName != null || !note.isEmpty() ? shown : null);
	}

	long now()
	{
		return System.currentTimeMillis();
	}

	/** Any thread. */
	void onClient(Runnable r)
	{
		clientThread.invoke(r);
	}

	/** The sends in a reply that this version knows and that hold together; anything else is left out. */
	static List<Send> parse(JsonObject reply)
	{
		JsonElement sends = reply.get("sends");
		return list(sends == null || sends.isJsonArray() ? sends : null, Integer.MAX_VALUE, e ->
		{
			try
			{
				return read(e.getAsJsonObject());
			}
			catch (RuntimeException ex)
			{
				log.debug("Nib Tracker sent something unreadable", ex);
				return null;
			}
		});
	}

	private static Send read(JsonObject o)
	{
		JsonObject d = o.getAsJsonObject("data");
		Send s = new Send(o.get("kind").getAsString(), o.get("id").getAsString(), text(d.get("name"), MAX_NAME));
		if (s.name.isEmpty())
		{
			return null;
		}
		switch (s.kind)
		{
			case ROUTE:
				s.place = place(d);
				s.ways = list(d.get("ways"), MAX_WAYS, SiteSends::way);
				if (d.has("click") || d.has("see"))
				{
					s.end = new RouteClick.End(clicks(d.get("click"), MAX_CLICKS, true), list(d.get("see"), MAX_BOSSES, e -> words(e, MAX_NAME)));
				}
				return s.place == null ? null : s;
			case SETUP:
				for (JsonElement i : d.getAsJsonArray("items"))
				{
					int cell = i.getAsJsonArray().get(0).getAsInt(), item = i.getAsJsonArray().get(1).getAsInt();
					if (cell < 0 || cell > MAX_CELL || item <= 0)
					{
						return null;
					}
					s.cells.put(cell, item);
				}
				s.tab = d.has("tab") ? words(d.get("tab"), MAX_TAB) : null;
				s.tab = s.tab == null ? s.name : s.tab;
				s.icon = d.has("icon") ? Math.max(0, d.get("icon").getAsInt()) : 0;
				return s.cells.isEmpty() || d.getAsJsonArray("items").size() > MAX_ITEMS ? null : s;
			case BANK:
				// Half a bank is worse than the one the player has.
				s.tabs = all(d.getAsJsonArray("tabs"), MAX_BANK_TABS, SiteSends::tab);
				return s.tabs.isEmpty() ? null : s;
			case RUN:
				List<SentRun.Stop> stops = SentRun.split(all(d.getAsJsonArray("stops"), MAX_STOPS, SiteSends::stop));
				s.run = new SentRun(s.id, s.name, stops);
				s.whole = d.has("all") && d.get("all").getAsBoolean();
				return stops.isEmpty() ? null : s;
			default:
				return null;
		}
	}

	private static SentSetup.Tab tab(JsonElement e)
	{
		JsonObject t = e.getAsJsonObject();
		String name = words(t.get("n"), MAX_TAB);
		int[] cells = Arrays.stream(t.get("c").getAsString().split(",", -1)).mapToInt(id -> id.isEmpty() ? 0 : Integer.parseInt(id)).toArray();
		boolean any = Arrays.stream(cells).anyMatch(id -> id > 0);
		return name == null || !any || cells.length > MAX_BANK_CELLS ? null : new SentSetup.Tab(name, Math.max(0, t.get("i").getAsInt()), cells);
	}

	private static SentRun.Stop stop(JsonElement e)
	{
		JsonObject s = e.getAsJsonObject();
		String name = words(s.get("n"), MAX_NAME);
		WorldPoint place = place(s);
		JsonArray jobs = s.getAsJsonArray("do"), patches = s.getAsJsonArray("at");
		if (name == null || place == null || jobs.size() > MAX_JOBS || patches.size() > MAX_PATCHES)
		{
			return null;
		}
		return new SentRun.Stop(name, place, s.has("way") ? way(s.get("way")) : null, list(jobs, MAX_JOBS, j -> text(j, MAX_JOB)),
			list(patches, MAX_PATCHES, p -> new String[]{p.getAsJsonArray().get(0).getAsString(), p.getAsJsonArray().get(1).getAsString()}),
			s.has("run") ? words(s.get("run"), MAX_TAB) : null);
	}

	/** What {@code read} makes of a list's first {@code max} that it doesn't turn down; none when there's no list. */
	private static <T> List<T> list(JsonElement from, int max, Function<JsonElement, T> read)
	{
		List<T> out = new ArrayList<>();
		for (JsonElement e : from == null ? new JsonArray() : from.getAsJsonArray())
		{
			T one = read.apply(e);
			if (one != null && out.size() < max)
			{
				out.add(one);
			}
		}
		return out;
	}

	/** The same, or none when it turns one down or there are more than {@code max}. */
	private static <T> List<T> all(JsonArray from, int max, Function<JsonElement, T> read)
	{
		List<T> out = list(from, max, read);
		return out.size() == from.size() ? out : Collections.emptyList();
	}

	/** Plain text, no longer than it may be. */
	private static String text(JsonElement e, int max)
	{
		String s = Text.removeTags(e.getAsString()).replaceAll("[<>]", "").trim();
		return s.substring(0, Math.min(s.length(), max));
	}

	/** The same, or null for nothing. */
	private static String words(JsonElement e, int max)
	{
		String s = text(e, max);
		return s.isEmpty() ? null : s;
	}

	private static WorldPoint place(JsonObject d)
	{
		int x = d.get("x").getAsInt(), y = d.get("y").getAsInt(), plane = d.get("p").getAsInt();
		boolean ok = x >= 0 && x < 16384 && y >= 0 && y < 16384 && plane >= 0 && plane < 4;
		return ok ? new WorldPoint(x, y, plane) : null;
	}

	private static RouteSteps.Way way(JsonElement e)
	{
		JsonObject w = e.getAsJsonObject();
		WorldPoint land = place(w);
		String name = words(w.get("n"), MAX_NAME);
		if (land == null || name == null)
		{
			return null;
		}
		RouteSteps.Way way = new RouteSteps.Way(name, land, list(w.getAsJsonArray("s"), MAX_STEPS, s -> words(s, MAX_STEP)));
		way.clicks = clicks(w.get("c"), MAX_STEPS, false);
		way.inside = w.has("in") && w.get("in").getAsBoolean();
		return way;
	}

	/** What to click: {@code say} for the ones that are steps of their own. */
	private static List<RouteClick> clicks(JsonElement from, int max, boolean say)
	{
		return list(from, max, e ->
		{
			JsonObject c = e.getAsJsonObject();
			WorldPoint at = place(c);
			String step = say ? words(c.get("s"), MAX_STEP) : null;
			return at == null || say && step == null ? null : new RouteClick(text(c.get("n"), MAX_NAME), text(c.get("o"), MAX_TAB), at, step);
		});
	}
}
