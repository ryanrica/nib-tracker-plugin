package com.nibtracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.ToString;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.FocusChanged;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.util.Text;

/**
 * What the player pressed "Send to RuneLite" on in Nib Tracker: a place to travel to, a farm run, a gear setup for
 * the bank or a whole bank laid out in tabs. Off unless the player turns it on. The website says that something is waiting in the replies the plugin gets anyway; only then,
 * or when the player comes back to RuneLite, logs in or presses Check now, does it ask, never on a timer. It sends nothing but
 * the plugin key and the ids it already has. Client thread, apart from where noted.
 */
@Slf4j
@Singleton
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

	/** One thing sent, checked: a route has a place, a setup has its cells (bank cell to item id), a bank has its tabs, a run its stops. */
	static final class Send
	{
		final String id;
		final String kind;
		final String name;
		final WorldPoint place;
		final Map<Integer, Integer> cells;
		/* The website's teleports and steps to a place. */
		List<RouteSteps.Way> ways = Collections.emptyList();
		/* What to click at the place, and the boss to look for. */
		RouteClick.End end = RouteClick.End.NONE;
		/* What to call a setup's tab, and the item to draw on it (0 for the weapon). */
		String tab;
		int icon;
		List<SentSetup.Tab> tabs = Collections.emptyList();
		SentRun run;

		private Send(String kind, String id, String name, WorldPoint place, Map<Integer, Integer> cells)
		{
			this.kind = kind;
			this.id = id;
			this.name = name;
			this.place = place;
			this.cells = cells;
			this.tab = name;
		}
	}

	/** What the panel shows: the names of what's held (null when none) and a note about the last check. */
	@ToString
	static final class Shown
	{
		final String route;
		final String setup;
		final String bank;
		final String note;
		/* How far along the route or the run they are, or null with neither. */
		final RouteProgress progress;

		Shown(String route, String setup, String bank, String note, RouteProgress progress)
		{
			this.route = route;
			this.setup = setup;
			this.bank = bank;
			this.note = note;
			this.progress = progress;
		}
	}

	private final NibTrackerApi api;
	private final NibTrackerConfig config;
	private final ScheduledExecutorService executor;
	private final SentRoute route;
	private final SentSetup setup;

	@Inject
	private ClientThread clientThread;

	private BooleanSupplier playing = () -> false;
	private Consumer<String> say = msg -> { };
	private Consumer<Shown> panel = shown -> { };

	/* The key this was switched on with, or null while it's off: a change starts it afresh. */
	private String onWith;
	private long askedAt;
	private boolean asking;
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

	@Inject
	SiteSends(NibTrackerApi api, NibTrackerConfig config, ScheduledExecutorService executor, SentRoute route, SentSetup setup)
	{
		this.api = api;
		this.config = config;
		this.executor = executor;
		this.route = route;
		this.setup = setup;
	}

	/** {@code panel} gets what to show, or null while the switch is off. */
	void start(BooleanSupplier playing, Consumer<String> say, Consumer<Shown> panel)
	{
		this.playing = playing;
		this.say = say;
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
		if (key == null ? onWith == null : key.equals(onWith))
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
			fetch(false);
		}
	}

	void login()
	{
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
			fetch(false);
		}
		if (route.tick())
		{
			routeOver();
		}
		keepRun();
		if (routeName != null && !Objects.equals(route.progress(), progress))
		{
			show();
		}
	}

	private void routeOver()
	{
		say.accept("Nib Tracker: " + route.arrived());
		routeName = null;
		show();
	}

	/* A run's stops as they get done. */
	private void keepRun()
	{
		if (run != null && !run.saved().equals(config.sentRun()))
		{
			config.sentRun(run.saved());
		}
		String partDone = run == null ? null : run.partDone();
		if (partDone != null)
		{
			say.accept("Nib Tracker: " + partDone);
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

	/** The panel's Check now. */
	void check()
	{
		if (!playing.getAsBoolean())
		{
			note = "Log in first";
			show();
			return;
		}
		ask(true);
	}

	void clearRoute()
	{
		endRun();
		route.clear();
		routeName = null;
		show();
	}

	/** The panel's Show in bank: opens the setup now, or the next time the bank opens. */
	void openSetup()
	{
		setup.open();
	}

	/** The same for a whole bank: its first tab. */
	void openBank()
	{
		setup.openBank();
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
		if (!pressed && wait > 0 && key() != null && !asking && playing.getAsBoolean())
		{
			if (later == null || later.isDone())
			{
				later = executor.schedule(() -> onClient(() -> ask(false)), wait, TimeUnit.MILLISECONDS);
			}
			return;
		}
		fetch(pressed);
	}

	private void fetch(boolean pressed)
	{
		back = false;
		String key = key();
		if (key == null || asking || !playing.getAsBoolean())
		{
			return;
		}
		cancelLater();
		askedAt = now();
		asking = true;
		api.sent(key, new ArrayList<>(have.values()), r -> onClient(() -> {
			asking = false;
			apply(r, pressed);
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
					? "Nib Tracker: showing the way to " + s.name + "."
					: "Nib Tracker: " + s.name + " is marked on your world map. For a route to walk, add Shortest Path or Reimagined World Map from the Plugin Hub.");
				break;
			case RUN:
				endRun();
				s.run.resume(config.sentRun());
				if (s.run.over())
				{
					break;
				}
				run = s.run;
				routeName = s.name;
				boolean planned = route.show(run);
				say.accept("Nib Tracker: " + s.name + ", " + run.count() + ". Next: " + run.stop().name + "."
					+ (planned ? "" : " For a path to walk, add Shortest Path or Reimagined World Map from the Plugin Hub."));
				break;
			case SETUP:
				setupName = s.name;
				config.sentSetup(s.id);
				say.accept(setup.show(s.tab, s.icon, s.cells)
					? "Nib Tracker: \"" + s.name + "\" is in your bank as the tag tab \"" + setup.tab() + "\"."
					: "Nib Tracker: \"" + s.name + "\" is saved as the bank tag tab \"" + setup.tab() + "\". Turn on RuneLite's Bank Tags plugin to see it.");
				break;
			case BANK:
				config.sentBank(s.id);
				boolean shown = setup.showBank(s.tabs);
				bankName = tabCount(setup.bankTabs());
				say.accept("Nib Tracker: your bank is laid out in " + bankName + (shown ? "." : ". Turn on RuneLite's Bank Tags plugin to see them."));
				break;
		}
	}

	private static String tabCount(int n)
	{
		return n == 1 ? "1 tag tab" : n + " tag tabs";
	}

	private void forget()
	{
		cancelLater();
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
		panel.accept(onWith == null ? null : new Shown(routeName, setupName, bankName, note, progress));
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
		if (sends == null || !sends.isJsonArray())
		{
			return Collections.emptyList();
		}
		List<Send> out = new ArrayList<>();
		for (JsonElement e : sends.getAsJsonArray())
		{
			try
			{
				Send s = e.isJsonObject() ? read(e.getAsJsonObject()) : null;
				if (s != null)
				{
					out.add(s);
				}
			}
			catch (RuntimeException ex)
			{
				log.debug("Nib Tracker sent something unreadable", ex);
			}
		}
		return out;
	}

	private static Send read(JsonObject o)
	{
		String id = o.get("id").getAsString(), kind = o.get("kind").getAsString();
		JsonObject d = o.getAsJsonObject("data");
		String name = text(d.get("name"), MAX_NAME);
		if (name.isEmpty())
		{
			return null;
		}
		if (ROUTE.equals(kind))
		{
			WorldPoint place = place(d);
			if (place == null)
			{
				return null;
			}
			Send s = new Send(kind, id, name, place, null);
			s.ways = d.has("ways") ? ways(d.getAsJsonArray("ways")) : s.ways;
			if (d.has("click") || d.has("see"))
			{
				s.end = new RouteClick.End(d.has("click") ? clicks(d.getAsJsonArray("click"), MAX_CLICKS, true) : Collections.emptyList(),
					d.has("see") ? names(d.getAsJsonArray("see")) : Collections.emptyList());
			}
			return s;
		}
		if (SETUP.equals(kind))
		{
			JsonArray items = d.getAsJsonArray("items");
			Map<Integer, Integer> cells = new LinkedHashMap<>();
			for (JsonElement i : items)
			{
				int cell = i.getAsJsonArray().get(0).getAsInt(), item = i.getAsJsonArray().get(1).getAsInt();
				if (cell < 0 || cell > MAX_CELL || item <= 0)
				{
					return null;
				}
				cells.put(cell, item);
			}
			if (cells.isEmpty() || items.size() > MAX_ITEMS)
			{
				return null;
			}
			Send s = new Send(kind, id, name, null, cells);
			String tab = d.has("tab") ? text(d.get("tab"), MAX_TAB) : "";
			s.tab = tab.isEmpty() ? name : tab;
			s.icon = d.has("icon") ? Math.max(0, d.get("icon").getAsInt()) : 0;
			return s;
		}
		if (BANK.equals(kind))
		{
			Send s = new Send(kind, id, name, null, null);
			s.tabs = tabs(d.getAsJsonArray("tabs"));
			return s.tabs.isEmpty() ? null : s;
		}
		if (RUN.equals(kind))
		{
			List<SentRun.Stop> stops = stops(d.getAsJsonArray("stops"));
			if (stops.isEmpty())
			{
				return null;
			}
			Send s = new Send(kind, id, name, null, null);
			s.run = new SentRun(id, name, stops);
			return s;
		}
		return null;
	}

	/** A whole bank's tabs, or none when one of them doesn't hold together: half a bank is worse than the one the player has. */
	private static List<SentSetup.Tab> tabs(JsonArray from)
	{
		List<SentSetup.Tab> out = new ArrayList<>();
		for (JsonElement e : from)
		{
			JsonObject t = e.getAsJsonObject();
			String name = text(t.get("n"), MAX_TAB);
			String[] ids = t.get("c").getAsString().split(",", -1);
			int[] cells = new int[ids.length];
			boolean any = false;
			for (int i = 0; i < ids.length; i++)
			{
				cells[i] = ids[i].isEmpty() ? 0 : Integer.parseInt(ids[i]);
				any |= cells[i] > 0;
			}
			if (name.isEmpty() || !any || ids.length > MAX_BANK_CELLS || from.size() > MAX_BANK_TABS)
			{
				return Collections.emptyList();
			}
			out.add(new SentSetup.Tab(name, Math.max(0, t.get("i").getAsInt()), cells));
		}
		return out;
	}

	/** A farm run's stops, or none when one of them doesn't hold together. */
	private static List<SentRun.Stop> stops(JsonArray from)
	{
		List<SentRun.Stop> out = new ArrayList<>();
		for (JsonElement e : from)
		{
			JsonObject s = e.getAsJsonObject();
			String name = text(s.get("n"), MAX_NAME);
			WorldPoint place = place(s);
			List<RouteSteps.Way> way = Collections.emptyList();
			if (s.has("way"))
			{
				JsonArray one = new JsonArray();
				one.add(s.get("way"));
				way = ways(one);
			}
			List<String> jobs = new ArrayList<>();
			for (JsonElement j : s.getAsJsonArray("do"))
			{
				jobs.add(text(j, MAX_JOB));
			}
			List<String[]> patches = new ArrayList<>();
			for (JsonElement p : s.getAsJsonArray("at"))
			{
				patches.add(new String[]{p.getAsJsonArray().get(0).getAsString(), p.getAsJsonArray().get(1).getAsString()});
			}
			String part = s.has("run") ? text(s.get("run"), MAX_TAB) : "";
			if (name.isEmpty() || place == null || jobs.size() > MAX_JOBS || patches.size() > MAX_PATCHES || from.size() > MAX_STOPS)
			{
				return Collections.emptyList();
			}
			out.add(new SentRun.Stop(name, place, way.isEmpty() ? null : way.get(0), jobs, patches, part.isEmpty() ? null : part));
		}
		return out;
	}

	/** Plain text, no longer than it may be. */
	private static String text(JsonElement e, int max)
	{
		String s = Text.removeTags(e.getAsString()).replaceAll("[<>]", "").trim();
		return s.substring(0, Math.min(s.length(), max));
	}

	private static WorldPoint place(JsonObject d)
	{
		int x = d.get("x").getAsInt(), y = d.get("y").getAsInt(), plane = d.get("p").getAsInt();
		boolean ok = x >= 0 && x < 16384 && y >= 0 && y < 16384 && plane >= 0 && plane < 4;
		return ok ? new WorldPoint(x, y, plane) : null;
	}

	private static List<RouteSteps.Way> ways(JsonArray from)
	{
		List<RouteSteps.Way> out = new ArrayList<>();
		for (JsonElement e : from)
		{
			JsonObject w = e.getAsJsonObject();
			WorldPoint land = place(w);
			String name = text(w.get("n"), MAX_NAME);
			List<String> steps = new ArrayList<>();
			for (JsonElement step : w.getAsJsonArray("s"))
			{
				String s = text(step, MAX_STEP);
				if (!s.isEmpty() && steps.size() < MAX_STEPS)
				{
					steps.add(s);
				}
			}
			if (land != null && !name.isEmpty() && out.size() < MAX_WAYS)
			{
				RouteSteps.Way way = new RouteSteps.Way(name, land, steps);
				way.clicks = w.has("c") ? clicks(w.getAsJsonArray("c"), MAX_STEPS, false) : way.clicks;
				way.inside = w.has("in") && w.get("in").getAsBoolean();
				out.add(way);
			}
		}
		return out;
	}

	/** What to click: {@code say} for the ones that are steps of their own. */
	private static List<RouteClick> clicks(JsonArray from, int max, boolean say)
	{
		List<RouteClick> out = new ArrayList<>();
		for (JsonElement e : from)
		{
			JsonObject c = e.getAsJsonObject();
			WorldPoint at = place(c);
			String step = say ? text(c.get("s"), MAX_STEP) : null;
			if (at != null && out.size() < max && (step == null || !step.isEmpty()))
			{
				out.add(new RouteClick(text(c.get("n"), MAX_NAME), text(c.get("o"), MAX_TAB), at, step));
			}
		}
		return out;
	}

	private static List<String> names(JsonArray from)
	{
		List<String> out = new ArrayList<>();
		for (JsonElement e : from)
		{
			String n = text(e, MAX_NAME);
			if (!n.isEmpty() && out.size() < MAX_BOSSES)
			{
				out.add(n);
			}
		}
		return out;
	}
}
