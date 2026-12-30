package com.nibtracker;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.SwingUtilities;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.Notifier;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;
import net.runelite.http.api.item.ItemPrice;

/**
 * The character's goals from Nib Tracker (settings.goals), their progress, and a pop-up and chat line when one
 * completes. Progress is worked out by GoalProgress for the built-in goal types; for the rest the server's is shown.
 * Client thread unless noted.
 */
@Slf4j
@Singleton
class GoalTracker
{
	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private NibTrackerConfig config;

	@Inject
	private GoalPopup popup;

	@Inject
	private SlayerTracker slayer;

	@Inject
	private GoalOverlay overlay;

	@Inject
	private ConfigManager configManager;

	@Inject
	private SkillIconManager skillIcons;

	@Inject
	private FarmingTracker farmingTracker;

	@Inject
	private Notifier notifier;

	@Inject
	private Gson gson;

	/* The id the current Slayer task has in the panel and on screen. */
	static final String SLAYER_TASK = "slayer-task";
	/* Ids for the daily tasks and farming icons on the game screen. */
	static final String DAILIES = "dailies";
	static final String FARMING = "farming";
	/* The game-screen boxes for things pinned from the Daily tasks and Farming tabs. */
	private static final String DAILIES_BOX = "Daily tasks";
	private static final String FARMING_BOX = "Farming";
	/* Old group pins (dailies, farming, farming:<Label>) each keep a box of their own, as before boxes: "legacy:" + the pin.
	   A box with one entry has no title line, so this key is never shown. */
	private static final String LEGACY_BOX = "legacy:";

	/* Daily tasks and farm timers from the server; tasks ticked off here (id -> when next due) until the server has them. */
	private List<Routines.Daily> dailies = Collections.emptyList();
	private List<Routines.Patch> feedFarm = Collections.emptyList();
	/* The one run over every kind of patch, stop by stop, with each stop's teleports (see Routines.Stop). */
	private List<Routines.Stop> feedRoute = Collections.emptyList();
	/* The stops at patches RuneLite has nothing on (see Routines.unseen). */
	private Map<String, Routines.Stop> feedUnseen = Collections.emptyMap();
	/* The farm runs saved on the website. */
	private List<Routines.Run> feedRuns = Collections.emptyList();
	/* The player's live bingo boards, for the panel's Bingo tab. */
	private List<Routines.Board> feedBingo = Collections.emptyList();
	/* The patches shown: worked out here from Time Tracking, with the feed's travel and run order (see farmRows). */
	private List<Routines.Patch> farm = Collections.emptyList();
	private PatchPredictor predictor;
	private FarmPlan plan;
	/* Every patch there is, and the player's as they are with the rest after them. */
	private List<Routines.Patch> all = Collections.emptyList();
	private List<Routines.Patch> every = Collections.emptyList();
	private final Map<String, Long> tickedOff = new HashMap<>();
	/* Whether each daily task was due when last looked at, so one getting done can have a pop-up. */
	private final Map<String, Boolean> dailyWasDue = new HashMap<>();
	/* Whether everything in each farm run was ready when last looked at (see PatchGroups.justReady). */
	private final Map<String, Boolean> runWasReady = new HashMap<>();
	/* Titles in on-screen hover text. */
	private static final Color TIP_TITLE = new Color(0xFF, 0x98, 0x1F);
	private long lastMinute;
	/* Claim flags already counted (task keys), until the daily reset puts them back to 0. */
	private final Set<String> signalSent = new HashSet<>();
	/* Miscellania as the game last said (due or not), and as last told to Nib Tracker; null when not known. */
	private Boolean misc;
	private Boolean miscSent;
	/* Tears of Guthix: whether a game was going on at the last change, and whether tears were collected in it. */
	private int togCollecting;
	private boolean togSawTears;
	/* Miscellania's last trusted approval reading and when it was read (epoch ms), per RuneScape profile. */
	private static final String MISC_APPROVAL_KEY = "miscApproval";
	private static final String MISC_APPROVAL_AT_KEY = "miscApprovalAt";
	/* The raw approval varbit last seen, per RuneScape profile: outside the kingdom only a change from it is news. */
	private static final String MISC_SEEN_KEY = "miscSeen";
	/* Whether Royal Trouble is done (approval drops slower), read once per login; null until read. */
	private Boolean royalTrouble;

	private EventSink sink;
	private int slayerSeen = -1;
	/* Each Slayer task's picture (see taskIcon), read once. */
	private Map<String, Integer> taskIcons;
	/* The server's notice for the panel's status line, or empty. */
	private String notice = "";
	/* The notices the server can ask for (settings "notice": one of these codes). The words are the plugin's own, so
	   the server can't make the panel say anything else; an unknown code shows nothing. */
	private static final Map<String, String> NOTICES = new HashMap<>();

	static
	{
		NOTICES.put("update", "A newer Nib Tracker plugin is out. Update it from the Plugin Hub to keep everything syncing.");
		NOTICES.put("key_revoked", "Your plugin key no longer works. Make a new one on Nib Tracker's Account page and paste it in this plugin's settings.");
		NOTICES.put("maintenance", "Nib Tracker is down for maintenance. Nothing is lost: what you do is sent once it's back.");
		// For anything else Nib Tracker wants to say: points to the site, where the words can be anything.
		NOTICES.put("news", "There's news for you on Nib Tracker. Open it to see.");
	}
	/* Icons for the on-screen goals, and item ids found by name, so each is looked up once. */
	private final Map<String, BufferedImage> overlayIcons = new HashMap<>();
	private final Map<String, Integer> itemIds = new HashMap<>();
	private GoalsPanel panel;

	private List<GoalProgress.Goal> goals = Collections.emptyList();
	private JsonElement lastGoals;
	private String planner;
	private boolean received;
	/* False while the server is older than the goals feed (its settings have no "goals"). */
	private boolean serverGoals;
	private final GoalProgress.Facts facts = new GoalProgress.Facts();
	/* Canonical item id -> quantity, per container (bank, inventory, worn). */
	private final Map<Integer, Map<Integer, Long>> containers = new HashMap<>();
	/* The containers changed since item names were last counted from them (that lookup is skipped otherwise). */
	private boolean namesDirty = true;
	/* Whether each goal was done when last worked out this session: a completion is a change from false to true. */
	private final Map<String, Boolean> wasDone = new HashMap<>();
	/* Goals already announced while RuneLite has been open, kept through logouts and hops: goals the server still had as
	   unfinished at the next login would otherwise pop up again. */
	private final Set<String> announced = new HashSet<>();
	/* Goals finished while RuneLite has been open (kept through logouts and hops). Only these show as Completed: goals
	   finished in an earlier session stay out of the panel, so the list never builds up. */
	private final Set<String> finishedThisSession = new HashSet<>();
	private volatile boolean dirty;
	private boolean questsDirty;
	/* Which goals last moved, for the panel's Working on; read once per login, null until then. */
	private LatestFirst latest;
	/* The goals or the bank came in since the goals were last looked at: what that changes isn't the player getting further. */
	private boolean quiet;
	/* Levels, quests and kill counts come in over the first few seconds after a login (epoch seconds, and how many). */
	private long settled;
	private static final int SETTLE = 15;
	private static final String LATEST_KEY = "latestGoals";
	/* What the panel shows now, so it's only rebuilt when something on it changes. */
	private String shown;

	void start(EventSink sink, GoalsPanel panel)
	{
		finishedThisSession.clear();
		announced.clear();
		this.sink = sink;
		this.panel = panel;
		if (predictor == null)
		{
			// The tables in the jar, read once and off the client thread.
			plan = FarmPlan.load(gson);
			predictor = PatchPredictor.load(gson);
			all = predictor.every();
		}
		dirty = true;
	}

	/** Swing thread. Puts a goal on the game screen, or takes it off; remembered in the plugin's settings. */
	void togglePin(String id)
	{
		Set<String> pins = pins();
		if (!pins.remove(id))
		{
			pins.add(id);
		}
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.PINNED_GOALS, String.join(",", pins));
		dirty = true;
	}

	/** Swing thread. Adds a row to its tab's favourites, or takes it off; remembered in the plugin's settings. */
	void toggleFavourite(String tab, String id)
	{
		Map<String, Set<String>> favourites = Favourites.parse(config.favourites());
		Favourites.toggle(favourites, tab, id);
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.FAVOURITES, Favourites.write(favourites));
		dirty = true;
	}

	/** Swing thread. Sets a tab's favourites all at once (the Farming picker's Done), in this order. */
	void setFavourites(String tab, List<String> ids)
	{
		Map<String, Set<String>> favourites = Favourites.parse(config.favourites());
		Favourites.setAll(favourites, tab, ids);
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.FAVOURITES, Favourites.write(favourites));
		dirty = true;
	}

	/** Swing thread. Saves one of the player's own farm runs (a new one for a null id), and whether it shows on the first page and on the game screen. */
	void saveRun(String id, String name, Collection<String> patches, boolean first, boolean screen)
	{
		Map<String, Set<String>> lists = Favourites.parse(config.favourites());
		String saved = OwnRuns.save(lists, id, name, patches);
		if (first == lists.getOrDefault(Favourites.HIDDEN_RUNS, Collections.emptySet()).contains(saved))
		{
			Favourites.toggle(lists, Favourites.HIDDEN_RUNS, saved);
		}
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.FAVOURITES, Favourites.write(lists));
		if (screen != pins().contains(Favourites.runPin(saved)))
		{
			togglePin(Favourites.runPin(saved));
		}
		dirty = true;
	}

	/** Swing thread. Adds a patch to one of the player's own farm runs, or takes it out. */
	void toggleInRun(String id, String patch)
	{
		OwnRuns.of(Favourites.parse(config.favourites())).stream().filter(r -> r.id.equals(id)).findFirst()
			.ifPresent(r -> toggleFavourite(id + ":" + r.name, patch));
	}

	/** Swing thread. Deletes one of the player's own farm runs. */
	void deleteRun(String id)
	{
		Map<String, Set<String>> lists = Favourites.parse(config.favourites());
		OwnRuns.delete(lists, id);
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.FAVOURITES, Favourites.write(lists));
		if (pins().contains(Favourites.runPin(id)))
		{
			togglePin(Favourites.runPin(id));
		}
		dirty = true;
	}

	/** Swing thread. Saves Overview's section order after a heading is dragged or moved. */
	void setOverviewOrder(List<String> order)
	{
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.OVERVIEW_ORDER, String.join(",", order));
		dirty = true;
	}

	/** Swing thread. Puts the tip on moving sections away for good. */
	void hideOverviewTip()
	{
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.OVERVIEW_TIP_HIDDEN, true);
		dirty = true;
	}

	private Set<String> pins()
	{
		Set<String> out = new LinkedHashSet<>();
		for (String s : config.pinnedGoals().split(","))
		{
			if (!s.trim().isEmpty())
			{
				out.add(s.trim());
			}
		}
		return out;
	}

	/** Logged in and stats loaded. */
	void login()
	{
		dirty = true;
		questsDirty = true;
		// Tasks already claimed today count as done, quietly: no pop-up for what was done before logging in.
		togCollecting = client.getVarbitValue(VarbitID.TOG_MINIGAME_COLLECTING);
		royalTrouble = Quest.ROYAL_TROUBLE.getState(client) == QuestState.FINISHED;
		checkDailies(false);
	}

	/** Any thread. Shows the panel again on the next tick, e.g. after the sync settings change. */
	void refresh()
	{
		dirty = true;
	}

	/** Logged out, hopped, or the plugin stopped: everything here belonged to that character. */
	void reset()
	{
		goals = Collections.emptyList();
		lastGoals = null;
		planner = null;
		received = false;
		serverGoals = false;
		facts.xp.clear();
		facts.levels.clear();
		facts.kc.clear();
		facts.clog.clear();
		facts.quests.clear();
		facts.bank.clear();
		facts.carried.clear();
		facts.bankSeen = false;
		containers.clear();
		namesDirty = true;
		wasDone.clear();
		signalSent.clear();
		dailyWasDue.clear();
		runWasReady.clear();
		misc = null;
		miscSent = null;
		royalTrouble = null;
		togCollecting = 0;
		togSawTears = false;
		latest = null;
		popup.reset();
		overlay.set(Collections.emptyList());
		dirty = true;
	}

	/** Any thread. New settings from the server, and the planner character this one syncs into. */
	void settingsChanged(JsonObject settings, String plannerAccount)
	{
		clientThread.invoke(() -> {
			received = true;
			serverGoals = settings.has("goals");
			planner = plannerAccount;
			JsonElement g = settings.get("goals");
			if (!sink.allowed("goals", true))
			{
				g = null;
			}
			if (!Objects.equals(g, lastGoals))
			{
				lastGoals = g;
				goals = GoalProgress.parse(g);
				questsDirty = true;
				quiet = true;
			}
			List<Routines.Daily> before = dailies;
			dailies = Routines.dailies(settings.get("dailies"));
			if (sink.active())
			{
				webTopUp(before);
				checkDailies(false); // tasks claimed before the feed came count now, quietly
			}
			feedFarm = Routines.farm(settings.get("farm"));
			feedRoute = Routines.route(settings.get("route"));
			feedUnseen = Routines.unseen(settings.get("unseen"));
			feedRuns = Routines.runs(settings.get("runs"));
			feedBingo = Routines.bingo(settings.get("bingo"));
			JsonElement aliases = settings.get("kcAliases");
			if (aliases != null && aliases.isJsonObject())
			{
				Map<String, String> m = new HashMap<>();
				for (Map.Entry<String, JsonElement> e : aliases.getAsJsonObject().entrySet())
				{
					if (e.getValue().isJsonPrimitive())
					{
						m.put(e.getKey(), e.getValue().getAsString());
					}
				}
				facts.kcAliases = m;
			}
			notice = noticeText(settings.get("notice"));
			dirty = true;
		});
	}

	/** A chat event the plugin parsed (whether or not it's sent). */
	void onParsed(String type, JsonObject data)
	{
		switch (type)
		{
			case "kc":
				facts.kc.merge(GoalProgress.metric(data.get("boss").getAsString(), facts.kcAliases), data.get("count").getAsInt(), Math::max);
				break;
			case "clog_new":
				facts.clog.add(data.get("item").getAsString().toLowerCase(Locale.ROOT));
				break;
			case "quest_done":
				questsDirty = true;
				break;
			default:
				return;
		}
		dirty = true;
	}

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		dirty = true;
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		int id = e.getContainerId();
		if (id != InventoryID.BANK && id != InventoryID.SEED_VAULT && id != InventoryID.INV && id != InventoryID.WORN)
		{
			return;
		}
		Map<Integer, Long> counts = new HashMap<>();
		ItemContainer c = e.getItemContainer();
		if (c != null)
		{
			for (Item it : c.getItems())
			{
				if (ContainerTracker.owned(it, i -> itemManager.getItemComposition(i).getPlaceholderTemplateId()))
				{
					counts.merge(itemManager.canonicalize(it.getId()), (long) it.getQuantity(), Long::sum);
				}
			}
		}
		containers.put(id, counts);
		namesDirty = true;
		dirty = true;
	}

	/** Once a game tick: works the goals out again if anything changed. */
	void tick()
	{
		if (slayer.version() != slayerSeen)
		{
			slayerSeen = slayer.version();
			dirty = true;
		}
		// Timers count down a minute at a time.
		long minute = System.currentTimeMillis() / Routines.MINUTE;
		if (minute != lastMinute)
		{
			lastMinute = minute;
			dirty = true;
			if (sink.active())
			{
				updateMisc(true); // approval drops a little each day while you're away
			}
		}
		if (!dirty)
		{
			return;
		}
		dirty = false;
		if (!sink.active())
		{
			overlay.set(Collections.emptyList());
			refreshPanel(Collections.emptyList(), new GoalsPanel.Extras());
			return;
		}
		// Also with no goals: the Slayer task, farming and daily tasks still show.
		List<GoalsPanel.Row> rows = goalRows();
		Set<String> pins = pins();
		List<GoalOverlay.Entry> onScreen = new ArrayList<>();
		for (GoalsPanel.Row r : rows)
		{
			r.pinned = pins.contains(r.id);
			// Finished goals leave the screen by themselves, so it only shows what's still to do.
			if (r.pinned && !r.done)
			{
				// In its home tab's box, also when pinned from Overview.
				onScreen.add(goalEntry(r, r.category));
			}
		}
		long now = System.currentTimeMillis();
		GoalsPanel.Extras extras = extras(now, pins, onScreen, rows);
		extras.latest.addAll(latestGoals(rows, extras.favourites, now / 1000));
		onScreen.removeIf(e -> e.waiting && !config.screenTimers());
		overlay.set(onScreen);
		refreshPanel(rows, extras);
	}

	/**
	 * The open goals' ids, the one that last moved first (see LatestFirst), the Slayer task among them. When each moved is
	 * kept for this character, so the order is still there tomorrow.
	 */
	private List<String> latestGoals(List<GoalsPanel.Row> rows, Map<String, Set<String>> favourites, long now)
	{
		if (latest == null)
		{
			latest = new LatestFirst(configManager.getRSProfileConfiguration(NibTrackerConfig.GROUP, LATEST_KEY));
			settled = now + SETTLE;
		}
		for (GoalsPanel.Row r : rows)
		{
			LatestFirst.Kind kind = r.skill == null ? LatestFirst.Kind.STEP : r.skill == Skill.HITPOINTS ? LatestFirst.Kind.HITPOINTS : LatestFirst.Kind.XP;
			latest.look(r.id, r.parent.isEmpty() ? r.id : r.parent, r.title + r.detail + r.hint + r.done, kind, quiet || now < settled, now);
		}
		// Quiet until the goals themselves have been seen once: the Slayer task's row comes in before them.
		quiet = false;
		String save = latest.save(now);
		if (save != null)
		{
			configManager.setRSProfileConfiguration(NibTrackerConfig.GROUP, LATEST_KEY, save);
		}
		GoalLayout.Layout layout = GoalLayout.of(rows);
		List<GoalLayout.Group> open = new ArrayList<>();
		layout.sections.values().forEach(open::addAll);
		rows.stream().filter(r -> SLAYER_TASK.equals(r.id)).forEach(r -> open.add(new GoalLayout.Group(r, Collections.emptyList())));
		Set<String> starred = favourites.values().stream().flatMap(Set::stream).collect(Collectors.toSet());
		latest.sort(open, starred);
		return open.stream().map(g -> g.main.id).collect(Collectors.toList());
	}

	/** A goal on the game screen, in the given box. */
	private GoalOverlay.Entry goalEntry(GoalsPanel.Row r, String box)
	{
		// The detail line: what to do (a combat achievement's task) or what's left ("250,964 XP left").
		String detail = !r.info.isEmpty() ? r.info : r.hint;
		return new GoalOverlay.Entry(box, overlayIcon(r), r.title, GoalProgress.shortText(r.detail, r.progress, false), detail,
			r.progress, false, tooltip(r, r.info, r.travel));
	}

	/** Goals as panel rows, announcing any that just completed. */
	private List<GoalsPanel.Row> goalRows()
	{
		readFacts();
		Map<String, GoalProgress.Result> results = new HashMap<>();
		for (GoalProgress.Goal g : goals)
		{
			GoalProgress.Result r = GoalProgress.compute(g, facts);
			results.put(g.id, r);
			if (GoalProgress.justCompleted(wasDone, announced, g.id, r.done))
			{
				finishedThisSession.add(g.id);
				completed(g);
			}
		}
		List<GoalsPanel.Row> rows = new ArrayList<>();
		for (GoalProgress.Goal g : goals)
		{
			GoalProgress.Result r = results.get(g.id);
			// A goal finished before this session is left out, unless it's a part of a main goal still open (it counts there).
			GoalProgress.Result main = g.parent.isEmpty() ? null : results.get(g.parent);
			if (r.done && !finishedThisSession.contains(g.id) && (main == null || main.done))
			{
				continue;
			}
			rows.add(row(g, r, link(g, planner)));
		}
		GoalsPanel.Row task = slayerTaskRow();
		if (task != null)
		{
			rows.add(task);
		}
		return rows;
	}

	/**
	 * The farm patches: worked out here from Time Tracking's saved data so they're current without the website open,
	 * each joined to the feed's row for its travel and run order. Only while linked and farming timers are on, as
	 * before; otherwise the feed's rows as they came.
	 */
	private List<Routines.Patch> farmRows(long now)
	{
		if (!localFarming())
		{
			return feedFarm;
		}
		return FarmRows.merge(predictor.predict(farmingTracker.entries(), now), feedFarm);
	}

	/** Client thread. The patches as Time Tracking last saved them, for a farm run on the game screen; none before the tables are read. */
	List<Routines.Patch> patches()
	{
		return predictor == null ? Collections.emptyList() : predictor.predict(farmingTracker.entries(), System.currentTimeMillis());
	}

	/** Client thread. Every patch there is, with where the game keeps it; none before the tables are read. */
	List<Routines.Patch> all()
	{
		return all;
	}

	/** Client thread. How many of each item the bank, the seed vault, the bag and what's worn held when last seen, by InventoryID. */
	Map<Integer, Map<Integer, Long>> items()
	{
		return containers;
	}

	/** Client thread. A farm run to follow, planned from where its patches are and how they're doing. */
	SentRun run(PatchGroups.Group g)
	{
		return plan.run(g.name, g.patches, every, System.currentTimeMillis());
	}

	/** Whether farming is worked out here from Time Tracking: while linked and farming timers are on. */
	private boolean localFarming()
	{
		return received && predictor != null && sink.allowed("farming", config.sendFarming());
	}

	/**
	 * Daily tasks and farm timers for the panel, and their icons on the game screen if chosen. A task ticked off here
	 * counts as done until Nib Tracker's own copy catches up.
	 */
	private GoalsPanel.Extras extras(long now, Set<String> pins, List<GoalOverlay.Entry> onScreen, List<GoalsPanel.Row> rows)
	{
		// Teleports the player has excluded give way to each stop's next best, everywhere a patch's way there is shown.
		List<String> skip = FarmRows.excluded(config.excludedTeleports());
		farm = FarmRows.skipTeleports(farmRows(now), feedRoute, skip);
		GoalsPanel.Extras x = new GoalsPanel.Extras();
		x.favouritesByRun = config.farmFavouritesView() == NibTrackerConfig.FarmFavourites.RUN_ORDER;
		x.overviewOrder.addAll(GoalLayout.overviewOrder(config.overviewOrder()));
		x.boards.addAll(feedBingo);
		x.overviewTipHidden = config.overviewTipHidden();
		for (Routines.Stop s : feedRoute)
		{
			x.stops.put(s.stop, new GoalsPanel.StopView(s.stop, s.place, FarmRows.pick(s, skip)));
		}
		x.dailiesOn = config.dailiesPanel();
		x.farmOn = config.farmingPanel();
		x.pins.addAll(pins);
		x.favourites.putAll(Favourites.parse(config.favourites()));
		// Spirit trees are shown on their own, never as farm timers.
		if (localFarming())
		{
			x.spiritTrees.addAll(predictor.spiritTrees(farmingTracker.entries(), now));
		}

		List<Routines.Daily> sorted = new ArrayList<>(dailies);
		Map<String, Long> dueAt = new HashMap<>();
		for (Routines.Daily d : sorted)
		{
			dueAt.put(d.id, dueAt(d));
		}
		sorted.sort(Comparator.comparing((Routines.Daily d) -> dueAt.get(d.id) > now).thenComparing(d -> d.label));
		List<Routines.Daily> dueNow = new ArrayList<>();
		for (Routines.Daily d : sorted)
		{
			long at = dueAt.get(d.id);
			boolean isDue = at <= now;
			// A task seen due this session that's now done (ticked here, or in Nib Tracker) gets a pop-up.
			Boolean before = dailyWasDue.put(d.id, isDue);
			if (Boolean.TRUE.equals(before) && !isDue)
			{
				dailyDone(d);
			}
			if (isDue)
			{
				dueNow.add(d);
			}
			x.dailies.add(new GoalsPanel.DailyView(d.id, d.label, status(d, at, now), d.how, isDue, DailySignals.icon(d)));
		}
		// On screen only while something is due: done for the day, it goes away by itself.
		if (pins.contains(DAILIES) && !dueNow.isEmpty())
		{
			StringBuilder tip = new StringBuilder("Daily tasks due");
			for (Routines.Daily d : dueNow)
			{
				tip.append("</br>").append(ColorUtil.wrapWithColorTag(Text.escapeJagex(d.label), TIP_TITLE));
				if (!d.how.isEmpty())
				{
					tip.append("</br>").append(Text.escapeJagex(d.how));
				}
			}
			onScreen.add(new GoalOverlay.Entry(LEGACY_BOX + DAILIES, itemManager.getImage(DailySignals.icon(dueNow.get(0))), "Daily tasks", dueNow.size() + " due", dueNow.get(0).label + (dueNow.size() > 1 ? " +" + (dueNow.size() - 1) + " more" : ""),
				(double) (sorted.size() - dueNow.size()) / sorted.size(), false, tip.toString()));
		}

		List<Routines.Run> runs = OwnRuns.of(x.favourites);
		runs.addAll(feedRuns);
		x.farmRuns.addAll(PatchGroups.of(farm, runs, x.list(Favourites.HIDDEN_RUNS), now));
		if (localFarming())
		{
			String ready = PatchGroups.justReady(x.farmRuns, runWasReady).stream().filter(g -> !x.list(Favourites.HIDDEN_RUNS).contains(g.key)).map(g -> g.name).collect(Collectors.joining(", "));
			if (!ready.isEmpty())
			{
				notifier.notify(config.runReady(), "Ready to farm again: " + ready);
			}
		}
		if (plan != null)
		{
			every = FarmRows.every(farm, FarmRows.travels(all, feedUnseen, skip));
			every.stream().skip(farm.size()).forEach(p -> x.unseen.add(view(p, now)));
			List<Routines.Patch> snapshot = every;
			x.route = ids -> plan.route(ids, snapshot, now);
			x.farmRuns.forEach(g -> g.stops = plan.stops(g.patches, every));
		}
		// The first page's number counts the runs it shows, not the ones kept off it.
		x.farmGroups.addAll(PatchGroups.of(PatchGroups.without(farm, x.farmRuns, x.list(Favourites.HIDDEN_RUNS)), now));
		Set<String> hidden = hiddenRegions();
		Map<String, List<Routines.Patch>> byRegion = new LinkedHashMap<>();
		for (Routines.Patch p : farm)
		{
			byRegion.computeIfAbsent(p.region, k -> new ArrayList<>()).add(p);
		}
		x.allRegions.addAll(byRegion.keySet());
		x.allRegions.sort(String::compareTo);
		x.hiddenRegions.addAll(hidden);
		List<Map.Entry<String, List<Routines.Patch>>> regions = new ArrayList<>(byRegion.entrySet());
		regions.sort(Comparator.comparingLong(e -> FarmRows.soonest(e.getValue(), now)));
		List<Routines.Patch> readyNow = new ArrayList<>();
		Routines.Patch next = null;
		boolean anyGrowing = false;
		// Every patch goes in x.patches (hiding is for the list of places only); only shown regions go in x.regions.
		for (Map.Entry<String, List<Routines.Patch>> e : regions)
		{
			List<Routines.Patch> ps = new ArrayList<>(e.getValue());
			ps.sort(Comparator.comparingLong(p -> FarmRows.soonest(p, now)));
			boolean shown = FarmGroups.shownInAll(ps.get(0), hidden);
			GoalsPanel.Region r = shown ? new GoalsPanel.Region(e.getKey(), Routines.summary(ps, now), ps.stream().anyMatch(p -> FarmRows.ready(p, now))) : null;
			for (Routines.Patch p : ps)
			{
				boolean isReady = FarmRows.ready(p, now);
				anyGrowing |= shown && FarmRows.growing(p);
				if (shown && isReady)
				{
					readyNow.add(p);
				}
				else if (shown && FarmRows.growing(p) && p.readyAt > now && (next == null || p.readyAt < next.readyAt))
				{
					next = p;
				}
				GoalsPanel.PatchView v = view(p, now);
				if (r != null)
				{
					r.patches.add(v);
				}
				x.patches.add(v);
			}
			if (r != null)
			{
				x.regions.add(r);
			}
		}
		// The Farming Guild contract, read from Time Tracking (held in memory, no disk read): there whenever there's farm
		// data, a contract, or it's pinned or favourited, so it never goes away ("No contract · talk to Jane" when none).
		int contractItem = farmingTracker.contractItemId();
		boolean contractKept = pins.contains(FarmGroups.CONTRACT_ID)
			|| x.list(FARMING_BOX).contains(FarmGroups.CONTRACT_ID);
		if (contractItem > 0 || !farm.isEmpty() || contractKept)
		{
			x.contract = FarmGroups.contractView(FarmGroups.contract(contractItem), farm, now);
		}
		x.patches.sort(Comparator.comparing((GoalsPanel.PatchView v) -> !v.ready).thenComparing(v -> v.status.length()).thenComparing(v -> v.status));
		// The old whole-farming pin shows only while something is growing or ready, as it did before patches had states.
		if (pins.contains(FARMING) && !x.regions.isEmpty() && anyGrowing)
		{
			StringBuilder tip = new StringBuilder(readyNow.isEmpty() ? "Farming" : "Ready to harvest");
			for (Routines.Patch p : readyNow)
			{
				tip.append("</br>").append(ColorUtil.wrapWithColorTag(Text.escapeJagex(p.region), TIP_TITLE)).append(": ").append(Text.escapeJagex(p.crop))
					.append(p.travel.isEmpty() ? "" : " (" + Text.escapeJagex(p.travel) + ")");
			}
			if (next != null)
			{
				tip.append("</br>Next: ").append(Text.escapeJagex(next.region)).append(", ").append(Text.escapeJagex(next.crop)).append(" in ").append(Routines.left(next.readyAt - now));
			}
			String detail = !readyNow.isEmpty() ? "Ready: " + readyNow.stream().map(p -> p.region).distinct().collect(Collectors.joining(", "))
				: next == null ? "" : "Next: " + next.region + ", " + next.crop;
			GoalOverlay.Entry e = new GoalOverlay.Entry(LEGACY_BOX + FARMING, skillIcons.getSkillImage(Skill.FARMING, true), "Farming",
				!readyNow.isEmpty() ? readyNow.size() + " ready" : next == null ? "Growing" : Routines.left(next.readyAt - now), detail,
				-1, !readyNow.isEmpty(), tip.toString());
			e.waiting = next != null;
			onScreen.add(e);
		}
		// One kind of patch on screen (Herbs, say): how many are ready, and the run to do them in, with each stop's teleport.
		for (String pin : pins)
		{
			// Only old "farming:Herbs" pins; the Special, All trees, kind and contract pins aren't kind labels.
			if (pin.equals(Favourites.SPECIAL_PIN) || pin.equals(Favourites.TREES_PIN) || !Favourites.isLegacyKindPin(pin))
			{
				continue;
			}
			String kind = pin.substring(FARMING.length() + 1);
			List<Routines.Patch> ps = new ArrayList<>();
			for (Routines.Patch p : farm)
			{
				if (kind.equals(p.kindLabel) && !hidden.contains(p.region))
				{
					ps.add(p);
				}
			}
			// Like the old whole-farming pin: only while one of them is growing or ready.
			if (FarmRows.anyGrowing(ps))
			{
				onScreen.add(kindEntry(LEGACY_BOX + pin, kind, ps, now));
			}
		}
		pinnedSingles(now, pins, onScreen, x, rows, sorted, dueAt);
		return x;
	}

	private GoalsPanel.PatchView view(Routines.Patch p, long now)
	{
		boolean ready = FarmRows.ready(p, now);
		GoalsPanel.PatchView v = new GoalsPanel.PatchView(p.region, FarmRows.title(p), FarmRows.status(p, now), p.travel, p.travelHow, ready, p.itemId);
		v.id = p.id();
		v.place = plan == null ? p.region : plan.called(v.id);
		v.name = p.name;
		v.kind = p.kind;
		v.state = p.state;
		v.progress = ready ? 1 : p.progress;
		v.attention = p.needsAttention();
		v.kindLabel = p.kindLabel;
		v.order = p.order;
		v.stop = p.stop;
		v.travelCat = p.travelCat;
		v.travelItem = p.travelItem;
		return v;
	}

	/**
	 * The pins from ▣ on single rows and group headers: a daily task (while due), a patch, the contract, Special, All
	 * trees, one kind of patch, and a tab's whole favourites list. Each goes in its tab's box, or its group's.
	 */
	private void pinnedSingles(long now, Set<String> pins, List<GoalOverlay.Entry> onScreen, GoalsPanel.Extras x,
		List<GoalsPanel.Row> rows, List<Routines.Daily> dailyList, Map<String, Long> dueAt)
	{
		String dailyPrefix = Favourites.dailyPin(""), patchPrefix = Favourites.patchPin(""), kindPrefix = Favourites.kindPin("");
		String favPrefix = Favourites.groupPin(""), regionPrefix = Favourites.regionPin(""), runPrefix = Favourites.runPin("");
		Map<String, Routines.Patch> patches = new HashMap<>();
		for (Routines.Patch p : farm)
		{
			patches.putIfAbsent(p.id(), p);
		}
		Map<String, Routines.Daily> daily = new HashMap<>();
		for (Routines.Daily d : dailyList)
		{
			daily.put(d.id, d);
		}
		for (String pin : pins)
		{
			if (pin.startsWith(dailyPrefix))
			{
				// Like the whole-dailies pin: on screen only while due, so it goes away once done.
				Routines.Daily d = daily.get(pin.substring(dailyPrefix.length()));
				if (d != null && dueAt.get(d.id) <= now)
				{
					onScreen.add(dailyEntry(d, dueAt.get(d.id), now, DAILIES_BOX));
				}
			}
			else if (pin.startsWith(patchPrefix))
			{
				// Always there while pinned: a ready patch stays until it's harvested or replanted, then shows its new state.
				Routines.Patch p = patches.get(pin.substring(patchPrefix.length()));
				if (p != null)
				{
					onScreen.add(patchEntry(p, now, FARMING_BOX));
				}
			}
			else if (pin.equals(FarmGroups.CONTRACT_ID))
			{
				if (x.contract != null)
				{
					onScreen.add(contractEntry(x.contract, FARMING_BOX));
				}
			}
			else if (pin.equals(Favourites.SPECIAL_PIN) || pin.equals(Favourites.TREES_PIN) || pin.startsWith(kindPrefix))
			{
				String key = pin.startsWith(kindPrefix) ? pin.substring(kindPrefix.length()) : null;
				String label = pin.equals(Favourites.SPECIAL_PIN) ? "Special" : pin.equals(Favourites.TREES_PIN) ? "All trees" : key;
				List<Routines.Patch> ps = new ArrayList<>();
				for (Routines.Patch p : farm)
				{
					if (key != null ? key.equals(p.kind) : pin.equals(Favourites.SPECIAL_PIN) ? FarmGroups.special(p.kind) : FarmGroups.tree(p.kind))
					{
						ps.add(p);
						if (key != null && !p.kindLabel.isEmpty())
						{
							label = p.kindLabel;
						}
					}
				}
				if (!ps.isEmpty())
				{
					onScreen.add(kindEntry(label, label, ps, now));
				}
			}
			else if (pin.startsWith(regionPrefix))
			{
				// A single location (Farming Guild): only while it has patches.
				for (Map.Entry<String, List<Routines.Patch>> e : pinnedRegions(Collections.singleton(pin), farm).entrySet())
				{
					onScreen.add(kindEntry(e.getKey(), e.getKey(), e.getValue(), now));
				}
			}
			else if (pin.startsWith(favPrefix))
			{
				String tab = pin.substring(favPrefix.length());
				favouritesBox(tab, x.list(tab), now, onScreen, x, rows, patches, daily, dueAt);
			}
			else if (pin.startsWith(runPrefix))
			{
				x.farmRuns.stream().filter(g -> g.key.equals(pin.substring(runPrefix.length()))).findFirst().ifPresent(g -> {
					List<Routines.Patch> ps = farm.stream().filter(p -> g.patches.contains(p.id())).collect(Collectors.toList());
					if (!ps.isEmpty())
					{
						onScreen.add(kindEntry(g.name, g.name, ps, now));
					}
				});
			}
		}
	}

	/** The patches of each region pinned with a farm:region: pin, by region name. A region with no patches isn't there. */
	static Map<String, List<Routines.Patch>> pinnedRegions(Collection<String> pins, List<Routines.Patch> farm)
	{
		String prefix = Favourites.regionPin("");
		Map<String, List<Routines.Patch>> out = new LinkedHashMap<>();
		for (String pin : pins)
		{
			if (!pin.startsWith(prefix))
			{
				continue;
			}
			String region = pin.substring(prefix.length());
			List<Routines.Patch> ps = new ArrayList<>();
			for (Routines.Patch p : farm)
			{
				if (region.equals(p.region))
				{
					ps.add(p);
				}
			}
			if (!ps.isEmpty())
			{
				out.put(region, ps);
			}
		}
		return out;
	}

	/**
	 * A tab's favourites on the game screen, live and ready (or due) ones first, less what's there already on its own: goals
	 * and tasks one by one, patches by kind, as a dozen herbs say no more than how many are ready.
	 */
	private void favouritesBox(String tab, Set<String> favs, long now, List<GoalOverlay.Entry> onScreen, GoalsPanel.Extras x,
		List<GoalsPanel.Row> rows, Map<String, Routines.Patch> patches, Map<String, Routines.Daily> daily, Map<String, Long> dueAt)
	{
		List<GoalOverlay.Entry> out = new ArrayList<>();
		if (FARMING_BOX.equals(tab))
		{
			if (favs.contains(FarmGroups.CONTRACT_ID) && x.contract != null && !x.pins.contains(FarmGroups.CONTRACT_ID))
			{
				out.add(contractEntry(x.contract, tab));
			}
			favs.stream().map(patches::get).filter(Objects::nonNull)
				.filter(p -> !x.pins.contains(Favourites.patchPin(p.id())) && !x.pins.contains(Favourites.kindPin(p.kind)))
				.collect(Collectors.groupingBy(p -> p.kindLabel, LinkedHashMap::new, Collectors.toList()))
				.forEach((kind, ps) -> out.add(ps.size() == 1 ? patchEntry(ps.get(0), now, tab) : kindEntry(tab, kind, ps, now)));
		}
		else if (DAILIES_BOX.equals(tab))
		{
			// Only the ones due, like a pinned task: done (or not due yet) they leave the screen until they're due again.
			favs.stream().map(daily::get).filter(d -> d != null && dueAt.get(d.id) <= now && !x.pins.contains(Favourites.dailyPin(d.id)))
				.forEach(d -> out.add(dailyEntry(d, dueAt.get(d.id), now, tab)));
		}
		else
		{
			for (String id : favs)
			{
				rows.stream().filter(r -> r.id.equals(id) && !x.pins.contains(id)).findFirst().ifPresent(r -> out.add(goalEntry(r, tab)));
			}
		}
		onScreen.addAll(FarmRows.readyFirst(out, e -> e.ready));
	}

	/** One patch on the game screen: its crop, status, growth bar and "region · name · teleport". */
	private GoalOverlay.Entry patchEntry(Routines.Patch p, long now, String box)
	{
		boolean ready = FarmRows.ready(p, now);
		BufferedImage icon = p.itemId > 0 ? itemManager.getImage(p.itemId) : skillIcons.getSkillImage(Skill.FARMING, true);
		StringBuilder tip = new StringBuilder(ColorUtil.wrapWithColorTag(Text.escapeJagex(p.region), TIP_TITLE))
			.append(": ").append(Text.escapeJagex(FarmRows.title(p))).append(" (").append(FarmRows.status(p, now)).append(')');
		if (!p.travel.isEmpty())
		{
			tip.append("</br>").append(Text.escapeJagex(p.travel));
		}
		if (!p.travelHow.isEmpty())
		{
			tip.append("</br>").append(Text.escapeJagex(p.travelHow));
		}
		GoalOverlay.Entry e = new GoalOverlay.Entry(box, icon, FarmRows.title(p), FarmRows.status(p, now), FarmRows.sub(p.region, p.name, p.travel),
			ready ? 1 : p.progress, ready, tip.toString());
		e.waiting = !ready && !p.needsAttention();
		return e;
	}

	/** The Farming Guild contract on the game screen, whatever crop it is now. */
	private GoalOverlay.Entry contractEntry(FarmGroups.ContractView v, String box)
	{
		BufferedImage icon = v.itemId > 0 ? itemManager.getImage(v.itemId) : skillIcons.getSkillImage(Skill.FARMING, true);
		StringBuilder tip = new StringBuilder(ColorUtil.wrapWithColorTag(Text.escapeJagex(v.title), TIP_TITLE))
			.append("</br>").append(Text.escapeJagex(v.value));
		if (!v.sub.isEmpty())
		{
			tip.append("</br>").append(Text.escapeJagex(v.sub));
		}
		GoalOverlay.Entry e = new GoalOverlay.Entry(box, icon, v.title, v.value, v.sub, v.progress, v.ready, tip.toString());
		e.waiting = v.progress >= 0 && !v.ready && !v.attention;
		return e;
	}

	/** One daily task on the game screen, with its item: how many it gives (in green) while it's due, or when it resets. */
	private GoalOverlay.Entry dailyEntry(Routines.Daily d, long at, long now, String box)
	{
		boolean due = at <= now;
		int amount = DailySignals.amount(d, client::getVarbitValue);
		String tip = ColorUtil.wrapWithColorTag(Text.escapeJagex(d.label), TIP_TITLE) + (d.how.isEmpty() ? "" : "</br>" + Text.escapeJagex(d.how));
		GoalOverlay.Entry e = new GoalOverlay.Entry(box, itemManager.getImage(DailySignals.icon(d)), d.label,
			due && amount > 0 ? String.valueOf(amount) : status(d, at, now), d.how, -1, due, tip);
		if (due)
		{
			e.words = "Due";
		}
		return e;
	}

	/** Due, or when it's next due; a by-approval task (Miscellania) has no timer, so it's Topped up instead. */
	private static String status(Routines.Daily d, long at, long now)
	{
		if (at <= now)
		{
			return "Due";
		}
		return d.condition() ? "Topped up" : "Resets in " + Routines.left(at - now);
	}

	/**
	 * When a task is next due (epoch ms): Nib Tracker's time, or later if it was ticked off here since. A by-approval
	 * task is due now (0) or never (Long.MAX_VALUE), from what the game last said, else from Nib Tracker.
	 */
	private long dueAt(Routines.Daily d)
	{
		if (d.condition())
		{
			boolean due = DailySignals.MISCELLANIA.equals(DailySignals.keyFor(d)) && misc != null ? misc : Boolean.TRUE.equals(d.due);
			return due ? 0 : Long.MAX_VALUE;
		}
		Long mine = tickedOff.get(d.id);
		if (mine != null && d.dueAt >= mine)
		{
			tickedOff.remove(d.id); // Nib Tracker has it now
			mine = null;
		}
		return Math.max(d.dueAt, mine == null ? 0 : mine);
	}

	/** One kind of patch on screen: ready count (or time to the next), and the run in order with each stop's teleport. */
	private GoalOverlay.Entry kindEntry(String box, String kind, List<Routines.Patch> ps, long now)
	{
		ps.sort(Comparator.comparingInt((Routines.Patch p) -> p.order > 0 ? p.order : Integer.MAX_VALUE).thenComparing(p -> p.region));
		List<Routines.Patch> ready = new ArrayList<>();
		for (Routines.Patch p : ps)
		{
			if (FarmRows.ready(p, now))
			{
				ready.add(p);
			}
		}
		Routines.Patch next = FarmRows.next(ps, now);
		// Stops with something ready, in run order: "1 Ardougne cloak 2  2 Camelot Teleport".
		Map<String, Routines.Patch> stops = new LinkedHashMap<>();
		for (Routines.Patch p : ready)
		{
			stops.putIfAbsent(p.region, p);
		}
		StringBuilder route = new StringBuilder();
		StringBuilder tip = new StringBuilder(ColorUtil.wrapWithColorTag(Text.escapeJagex(kind), TIP_TITLE));
		int n = 0;
		for (Routines.Patch p : stops.values())
		{
			n++;
			route.append(route.length() == 0 ? "" : "  ").append(n).append(' ').append(p.travel.isEmpty() ? p.region : p.travel);
			tip.append("</br>").append(n).append(". ").append(Text.escapeJagex(p.region)).append(p.travel.isEmpty() ? "" : ": " + Text.escapeJagex(p.travel));
			for (Routines.Patch q : ready)
			{
				if (q.region.equals(p.region))
				{
					tip.append("</br>    ").append(Text.escapeJagex(q.crop)).append(" (ready)");
				}
			}
		}
		if (stops.isEmpty() && next != null)
		{
			tip.append("</br>Next: ").append(Text.escapeJagex(next.region)).append(", ").append(Text.escapeJagex(next.crop)).append(" in ").append(Routines.left(next.readyAt - now));
		}
		int item = ps.get(0).itemId > 0 ? ps.get(0).itemId : FarmGroups.kindIcon(ps.get(0).kind);
		BufferedImage icon = item > 0 ? itemManager.getImage(item) : skillIcons.getSkillImage(Skill.FARMING, true);
		String value = !ready.isEmpty() ? ready.size() + " ready" : next == null ? FarmRows.idle(ps) : Routines.left(next.readyAt - now);
		String detail = route.length() > 0 ? route.toString() : next == null ? "" : "Next: " + next.region;
		GoalOverlay.Entry e = new GoalOverlay.Entry(box, icon, kind, value, detail, FarmRows.readyShare(ps, now), !ready.isEmpty(), tip.toString());
		e.waiting = ready.isEmpty() && ps.stream().noneMatch(Routines.Patch::needsAttention) || ps.stream().anyMatch(p -> FarmRows.growing(p) && !FarmRows.ready(p, now));
		return e;
	}

	/** A daily task that's just been done: the same pop-up and chat line as a goal. */
	private void dailyDone(Routines.Daily d)
	{
		if (config.goalChat())
		{
			chatMessageManager.queue(QueuedMessage.builder()
				.type(ChatMessageType.GAMEMESSAGE)
				.runeLiteFormattedMessage(new ChatMessageBuilder()
					.append(ChatColorType.HIGHLIGHT).append("Nib Tracker daily task done: ")
					.append(ChatColorType.NORMAL).append(Text.escapeJagex(d.label))
					.build())
				.build());
		}
		if (config.goalPopups())
		{
			popup.show("Daily task done!", "<col=ffffff>" + Text.escapeJagex(d.label) + "</col>");
		}
	}

	/** What hovering over a goal on the game screen shows: what it is, what's left, and how to get there. */
	private static String tooltip(GoalsPanel.Row r, String info, String travel)
	{
		StringBuilder t = new StringBuilder(ColorUtil.wrapWithColorTag(Text.escapeJagex(r.title), TIP_TITLE));
		if (!info.isEmpty())
		{
			t.append("</br>").append(Text.escapeJagex(info));
		}
		if (!r.hint.isEmpty() && !r.hint.equals(info))
		{
			t.append("</br>").append(Text.escapeJagex(r.hint));
		}
		if (!travel.isEmpty())
		{
			t.append("</br>Get there: ").append(Text.escapeJagex(travel));
		}
		return t.toString();
	}

	/** Swing thread. A daily task ticked off in the panel: tell Nib Tracker, and count it done here straight away. */
	void dailyDone(String id)
	{
		clientThread.invoke(() -> {
			for (Routines.Daily d : dailies)
			{
				if (d.id.equals(id))
				{
					markDone(d);
					return;
				}
			}
		});
	}

	/**
	 * Tells Nib Tracker a task is done, and counts it done here until Nib Tracker's copy catches up. Miscellania has no
	 * timer, so ticking it off saves full approval as today's reading, remembers the varbit as it is now (so its old
	 * value isn't taken as news), and tells Nib Tracker it's topped up (chore_state, not due). A reading in the kingdom,
	 * or the varbit changing, replaces it.
	 */
	private void markDone(Routines.Daily d)
	{
		if (d.condition() && DailySignals.MISCELLANIA.equals(DailySignals.keyFor(d)))
		{
			topUp();
			sendMisc(d, false);
			return;
		}
		tickedOff.put(d.id, Routines.nextDue(d, System.currentTimeMillis()));
		JsonObject data = new JsonObject();
		data.addProperty("id", d.id);
		String key = DailySignals.keyFor(d);
		if (!key.isEmpty())
		{
			data.addProperty("key", key);
		}
		data.addProperty("label", d.label);
		sink.emit("chore_done", data);
		dirty = true;
	}

	/**
	 * A task the game says is done: ticked off as if from the panel, if it's still due. Live, the pop-up and chat line
	 * follow as for any task done while due; quiet (at login, or when the feed arrives) it's just counted done.
	 */
	private void gameDone(Routines.Daily d, boolean live)
	{
		if (dueAt(d) > System.currentTimeMillis())
		{
			return; // done already, here or in Nib Tracker
		}
		if (!live)
		{
			dailyWasDue.put(d.id, false);
		}
		markDone(d);
	}

	/**
	 * Client thread, logged in. Reads the game's claim flags and Miscellania's approval, and ticks off what's newly done.
	 * Live is for a varbit that just changed; quiet is for login and new settings.
	 */
	private void checkDailies(boolean live)
	{
		Set<String> claimed = DailySignals.claimedToday(client::getVarbitValue, client::getVarpValue);
		signalSent.retainAll(claimed); // a flag back to 0 is the daily reset: it can count again
		for (Routines.Daily d : DailySignals.newlyDone(claimed, signalSent, dailies))
		{
			gameDone(d, live);
		}
		readMiscellania();
		updateMisc(live);
	}

	/** Saves the approval varbit with the time, when it can be trusted (see DailySignals). */
	private void readMiscellania()
	{
		if (client.getVarpValue(VarPlayerID.MISC_QUEST) <= 0)
		{
			return;
		}
		int approval = client.getVarbitValue(VarbitID.MISC_APPROVAL), coffer = client.getVarbitValue(VarbitID.MISC_COFFERS);
		Player me = client.getLocalPlayer();
		boolean inKingdom = me != null && DailySignals.KINGDOM_REGIONS.contains(me.getWorldLocation().getRegionID());
		if (!DailySignals.trusted(inKingdom, approval, coffer))
		{
			return;
		}
		long now = System.currentTimeMillis();
		if (DailySignals.approvalNews(inKingdom, approval, seenApproval(), savedApproval(), savedApprovalAt(), now))
		{
			saveMiscReading(approval, now);
		}
		saveSeen(approval);
	}

	/** Full approval as of now: ticked off here or in Nib Tracker. The varbit as it is now stays old news. */
	private void topUp()
	{
		saveMiscReading(DailySignals.MAX_APPROVAL, System.currentTimeMillis());
		saveSeen(client.getVarbitValue(VarbitID.MISC_APPROVAL));
		misc = false;
		miscSent = null;
		dirty = true;
	}

	/**
	 * Client thread, logged in. Miscellania ticked off in Nib Tracker (due in the old feed, not in the new) while the game
	 * still says due: taken as a top-up, as if ticked here, so it isn't sent back as due.
	 */
	private void webTopUp(List<Routines.Daily> before)
	{
		if (!Boolean.TRUE.equals(misc))
		{
			return;
		}
		for (Routines.Daily d : dailies)
		{
			if (d.condition() && DailySignals.MISCELLANIA.equals(DailySignals.keyFor(d)) && Boolean.FALSE.equals(d.due))
			{
				for (Routines.Daily b : before)
				{
					if (b.condition() && DailySignals.MISCELLANIA.equals(DailySignals.keyFor(b)) && Boolean.TRUE.equals(b.due))
					{
						topUp();
						return;
					}
				}
			}
		}
	}

	private Integer savedApproval()
	{
		return configManager.getRSProfileConfiguration(NibTrackerConfig.GROUP, MISC_APPROVAL_KEY, Integer.class);
	}

	private long savedApprovalAt()
	{
		Long at = configManager.getRSProfileConfiguration(NibTrackerConfig.GROUP, MISC_APPROVAL_AT_KEY, Long.class);
		return at == null ? 0 : at;
	}

	private Integer seenApproval()
	{
		return configManager.getRSProfileConfiguration(NibTrackerConfig.GROUP, MISC_SEEN_KEY, Integer.class);
	}

	/* Each write fires a settings change (and a panel refresh), so only what changed is written. */
	private void saveMiscReading(int approval, long at)
	{
		if (!Integer.valueOf(approval).equals(savedApproval()))
		{
			configManager.setRSProfileConfiguration(NibTrackerConfig.GROUP, MISC_APPROVAL_KEY, approval);
		}
		if (at != savedApprovalAt())
		{
			configManager.setRSProfileConfiguration(NibTrackerConfig.GROUP, MISC_APPROVAL_AT_KEY, at);
		}
	}

	private void saveSeen(int approval)
	{
		if (!Integer.valueOf(approval).equals(seenApproval()))
		{
			configManager.setRSProfileConfiguration(NibTrackerConfig.GROUP, MISC_SEEN_KEY, approval);
		}
	}

	/**
	 * Client thread, logged in. Works out whether Miscellania is due from the saved reading, shows it straight away, and
	 * tells Nib Tracker whenever its copy says otherwise. Also run each minute, so it turns due while you're away.
	 */
	private void updateMisc(boolean live)
	{
		if (royalTrouble == null)
		{
			royalTrouble = Quest.ROYAL_TROUBLE.getState(client) == QuestState.FINISHED;
		}
		Boolean m = DailySignals.miscellaniaDue(client.getVarpValue(VarPlayerID.MISC_QUEST) > 0, savedApproval(),
			savedApprovalAt(), System.currentTimeMillis(), royalTrouble);
		if (m != null && !m.equals(misc))
		{
			misc = m;
			dirty = true;
		}
		if (misc == null)
		{
			return;
		}
		for (Routines.Daily d : dailies)
		{
			if (DailySignals.MISCELLANIA.equals(DailySignals.keyFor(d)) && d.condition())
			{
				if (!live)
				{
					dailyWasDue.putIfAbsent(d.id, misc); // first sight only, so a live top-up's pop-up isn't swallowed
				}
				if (misc.equals(d.due))
				{
					miscSent = null; // Nib Tracker agrees; a later disagreement is sent again
				}
				else if (!misc.equals(miscSent))
				{
					sendMisc(d, misc);
				}
			}
		}
	}

	private void sendMisc(Routines.Daily d, boolean due)
	{
		JsonObject data = new JsonObject();
		data.addProperty("key", DailySignals.keyFor(d));
		data.addProperty("due", due);
		sink.emit("chore_state", data);
		miscSent = due;
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		if (!sink.active())
		{
			return;
		}
		int varbit = e.getVarbitId();
		if (varbit == VarbitID.TOG_TEARS_COLLECTED && e.getValue() > 0 && togCollecting != 0)
		{
			togSawTears = true;
		}
		else if (varbit == VarbitID.TOG_MINIGAME_COLLECTING)
		{
			int before = togCollecting;
			togCollecting = e.getValue();
			if (togCollecting == 0)
			{
				boolean played = DailySignals.tearsPlayed(before, togCollecting, togSawTears);
				togSawTears = false;
				for (Routines.Daily d : dailies)
				{
					if (played && DailySignals.TEARS.equals(DailySignals.keyFor(d)))
					{
						gameDone(d, true);
					}
				}
			}
		}
		if (varbit != -1 ? DailySignals.VARBITS.contains(varbit) : DailySignals.VARPS.contains(e.getVarpId()))
		{
			checkDailies(true);
		}
	}

	/** Swing thread. Shows a farming region in the panel, or hides it; remembered in the plugin's settings. */
	void toggleRegion(String region)
	{
		Set<String> hidden = hiddenRegions();
		if (!hidden.remove(region))
		{
			hidden.add(region);
		}
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.HIDDEN_FARM_REGIONS, String.join(",", hidden));
		dirty = true;
	}

	/** Swing thread. Sets every hidden farming region at once (the place picker's Done). */
	void setHiddenRegions(Set<String> hidden)
	{
		configManager.setConfiguration(NibTrackerConfig.GROUP, NibTrackerConfig.HIDDEN_FARM_REGIONS, String.join(",", hidden));
		dirty = true;
	}

	private Set<String> hiddenRegions()
	{
		Set<String> out = new LinkedHashSet<>();
		for (String s : config.hiddenFarmRegions().split(","))
		{
			if (!s.trim().isEmpty())
			{
				out.add(s.trim());
			}
		}
		return out;
	}

	/**
	 * The current Slayer task, a row of its own among the goals: its monster's picture, name, kills left, a bar for kills
	 * done out of the task, and Konar's area. How to get there is left to Nib Tracker (the row links to its
	 * Slayer page). Null when there's no task.
	 */
	private GoalsPanel.Row slayerTaskRow()
	{
		JsonObject t = slayer.current();
		if (t == null || !t.has("name") || t.get("remaining").getAsInt() <= 0)
		{
			return null;
		}
		String name = t.get("name").getAsString();
		int left = t.get("remaining").getAsInt(), amount = Math.max(left, t.has("amount") ? t.get("amount").getAsInt() : left);
		String where = t.has("location") ? t.get("location").getAsString() : "";
		GoalsPanel.Row row = new GoalsPanel.Row(SLAYER_TASK, "Skills", name,
			left + " left", "Slayer task" + (where.isEmpty() ? "" : ", " + where),
			amount > 0 ? (double) (amount - left) / amount : -1, false, 0, null, null, taskIcon(name), NibTrackerApi.SITE + "/#slayer");
		// Not a goal: left out of the goal count, and drawn by the panel's pages themselves.
		row.extra = true;
		row.info = (amount - left) + " of " + amount + " killed";
		return row;
	}

	/** The panel's words for the server's notice code, or empty for none or a code this plugin doesn't know. */
	static String noticeText(JsonElement code)
	{
		return code != null && code.isJsonPrimitive() ? NOTICES.getOrDefault(code.getAsString(), "") : "";
	}

	/**
	 * The item picture RuneLite's Slayer plugin shows for a task (slayer_tasks.json is its Task list), else the
	 * enchanted gem. Names are lower case without a leading "the" (the game says "Abyssal Sire", RuneLite "The ...").
	 */
	private int taskIcon(String name)
	{
		if (taskIcons == null)
		{
			taskIcons = new HashMap<>();
			try (InputStream in = GoalTracker.class.getResourceAsStream("slayer_tasks.json");
				Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				gson.fromJson(r, JsonObject.class).entrySet().forEach(e -> taskIcons.put(e.getKey(), e.getValue().getAsInt()));
			}
			catch (IOException | RuntimeException e)
			{
				log.debug("slayer_tasks.json can't be read", e);
			}
		}
		return taskIcons.getOrDefault(name.toLowerCase(Locale.ROOT).replaceFirst("^the ", ""), ItemID.SLAYER_GEM);
	}

	/** The icon for a goal on screen: its skill, its item, or a picture for its kind. Looked up once. */
	private BufferedImage overlayIcon(GoalsPanel.Row r)
	{
		if (GoalsPanel.PICTURES.containsKey(r.category))
		{
			return GoalsPanel.PICTURES.get(r.category);
		}
		String key = r.skill != null ? "skill:" + r.skill.name() : r.itemId > 0 ? "id:" + r.itemId : r.item != null ? "item:" + r.item.toLowerCase(Locale.ROOT) : "id:" + r.fallbackItem;
		BufferedImage cached = overlayIcons.get(key);
		if (cached != null)
		{
			return cached;
		}
		BufferedImage img = null;
		if (r.skill != null)
		{
			img = skillIcons.getSkillImage(r.skill, true);
		}
		else
		{
			int id = r.itemId > 0 ? r.itemId : r.item == null ? r.fallbackItem : itemIds.computeIfAbsent(r.item.toLowerCase(Locale.ROOT), k -> {
				for (ItemPrice p : itemManager.search(r.item))
				{
					if (p.getName().equalsIgnoreCase(r.item))
					{
						return p.getId();
					}
				}
				return r.fallbackItem;
			});
			if (id > 0)
			{
				img = itemManager.getImage(id);
			}
		}
		if (img != null)
		{
			overlayIcons.put(key, img);
		}
		return img;
	}

	/** A goal as the panel shows it: its section and icon come from its type and parameters. */
	static GoalsPanel.Row row(GoalProgress.Goal g, GoalProgress.Result r, String link)
	{
		String category = GoalProgress.category(g.type);
		Skill skill = null;
		String item = null;
		switch (g.type)
		{
			case "skill_level":
			case "skill_xp":
				skill = skill(g.str("skill"));
				break;
			case "clog_item":
			case "item_owned":
				item = g.str("item");
				break;
			default:
				break;
		}
		GoalsPanel.Row row = new GoalsPanel.Row(g.id, category, g.title, r.detail, r.hint, r.progress, r.done, g.points, skill,
			item == null || item.isEmpty() ? null : item, GoalsPanel.fallbackItem(category), link);
		row.itemId = "kc".equals(g.type) ? BossIcon.item(g.str("boss")) : item == null ? 0 : g.itemId();
		row.parent = g.parent;
		row.serverDone = g.done;
		row.partsDone = g.partsDone;
		row.partsTotal = g.partsTotal;
		row.info = g.info;
		row.travel = g.travel;
		row.tag = "combat_achievement".equals(g.type) || g.type.startsWith("diary") ? g.str("tier") : "quest".equals(g.type) && !r.done ? r.detail : "";
		return row;
	}

	private static Skill skill(String name)
	{
		String key = GoalProgress.skillKey(name);
		for (Skill s : Skill.values())
		{
			if (s.getName().equalsIgnoreCase(key))
			{
				return s;
			}
		}
		return null;
	}

	static final String WIKI = "https://oldschool.runescape.wiki/w/";

	/**
	 * Where clicking a goal goes. Quests open their wiki quick guide and achievement diaries their wiki page; everything
	 * else opens the goal in the Nib Tracker web app, which picks the page (a skill's setup, a boss plan, Slayer, Farm,
	 * or the wiki for an item no boss drops). The addresses are fixed here; only names and ids come from the server, and
	 * they're encoded.
	 */
	static String link(GoalProgress.Goal g, String planner)
	{
		switch (g.type)
		{
			case "quest":
				return g.str("quest").isEmpty() ? null : wiki(g.str("quest") + "/Quick guide");
			case "diary_task":
			case "diary_tier":
				return g.str("region").isEmpty() ? null : wiki(g.str("region") + " Diary");
			default:
				return NibTrackerApi.SITE + "/#goal=" + encode(g.id) + (planner == null ? "" : "&c=" + encode(planner));
		}
	}

	static String wiki(String page)
	{
		return WIKI + encode(page.trim().replace(' ', '_'));
	}

	private static String encode(String s)
	{
		try
		{
			return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
		}
		catch (UnsupportedEncodingException e)
		{
			return "";
		}
	}

	private void readFacts()
	{
		for (Skill s : Skill.values())
		{
			if (s != Skill.OVERALL)
			{
				String k = s.getName().toLowerCase(Locale.ROOT);
				facts.xp.put(k, (long) client.getSkillExperience(s));
				facts.levels.put(k, client.getRealSkillLevel(s));
			}
		}
		boolean items = false;
		for (GoalProgress.Goal g : goals)
		{
			if ("item_owned".equals(g.type))
			{
				items = true;
			}
			else if ("quest".equals(g.type) && questsDirty)
			{
				readQuest(g.str("quest"));
			}
		}
		questsDirty = false;
		if (items)
		{
			countItems();
		}
	}

	private void countItems()
	{
		if (namesDirty)
		{
			boolean bank = containers.containsKey(InventoryID.BANK);
			quiet |= bank != facts.bankSeen;
			facts.bankSeen = bank;
			facts.bank.clear();
			facts.carried.clear();
			names(containers.get(InventoryID.BANK), facts.bank);
			names(containers.get(InventoryID.SEED_VAULT), facts.bank);
			names(containers.get(InventoryID.INV), facts.carried);
			names(containers.get(InventoryID.WORN), facts.carried);
			namesDirty = false;
		}
	}

	/** Client thread. How something that isn't one of the player's goals stands, such as a step on the way to one. */
	GoalsPanel.Row look(GoalProgress.Goal g)
	{
		boolean done = false;
		String guide = link(g, null);
		switch (g.type)
		{
			case "quest":
				readQuest(g.str("quest"));
				break;
			case "skill_level":
				guide = NibTrackerApi.SITE + "/#skills/" + encode(g.str("skill").toLowerCase(Locale.ROOT));
				break;
			case "item_owned":
				countItems();
				guide = g.str("boss").isEmpty() ? wiki(g.str("item")) : NibTrackerApi.SITE + "/#battle/" + encode(g.str("boss"));
				break;
			case "diary_tier":
				done = ProgressTracker.diaryDone(client, g.str("region"), g.str("tier"));
				break;
		}
		return row(g, done ? new GoalProgress.Result(1, "", "", true) : GoalProgress.compute(g, facts), guide);
	}

	private void readQuest(String name)
	{
		for (Quest q : Quest.values())
		{
			if (q.getName().equalsIgnoreCase(name))
			{
				facts.quests.put(name.toLowerCase(Locale.ROOT), q.getState(client).name());
				return;
			}
		}
	}

	private void names(Map<Integer, Long> counts, Map<String, Long> into)
	{
		if (counts == null)
		{
			return;
		}
		for (Map.Entry<Integer, Long> e : counts.entrySet())
		{
			into.merge(itemManager.getItemComposition(e.getKey()).getMembersName().toLowerCase(Locale.ROOT), e.getValue(), Long::sum);
		}
	}

	private void completed(GoalProgress.Goal g)
	{
		String points = g.points > 0 ? " (+" + g.points + " points)" : "";
		if (config.goalChat())
		{
			chatMessageManager.queue(QueuedMessage.builder()
				.type(ChatMessageType.GAMEMESSAGE)
				.runeLiteFormattedMessage(new ChatMessageBuilder()
					.append(ChatColorType.HIGHLIGHT).append("Nib Tracker goal complete: ")
					.append(ChatColorType.NORMAL).append(Text.escapeJagex(g.title) + points)
					.build())
				.build());
		}
		if (config.goalPopups())
		{
			popup.show("Goal complete!", "<col=ffffff>" + Text.escapeJagex(g.title) + "</col>"
				+ (g.points > 0 ? "<br><br>+" + g.points + " Nib Tracker points" : ""));
		}
	}

	private void refreshPanel(List<GoalsPanel.Row> rows, GoalsPanel.Extras extras)
	{
		if (panel == null)
		{
			return;
		}
		String title = planner != null && sink.active() ? planner : GoalsPanel.HOME;
		String message;
		if (!config.syncEnabled() || config.pluginKey().trim().isEmpty())
		{
			message = "Turn on Sync to Nib Tracker and paste your plugin key in this plugin's settings to see your goals here.";
		}
		else if (!sink.active())
		{
			message = "Log in to see this character's goals.";
		}
		else if (!received)
		{
			message = "Connecting to Nib Tracker...";
		}
		else if (planner == null)
		{
			message = "Choose which planner character this one syncs into on Nib Tracker's Account page.";
		}
		else if (!serverGoals)
		{
			message = "Nib Tracker's server isn't sending goals yet. It needs updating (plugin.sql).";
		}
		else
		{
			// A notice from Nib Tracker (an update to get, a key that stopped working) shows in the panel, never on the
			// game screen.
			message = notice.isEmpty() ? null : notice;
		}
		StringBuilder key = new StringBuilder(title).append('|').append(message);
		for (GoalsPanel.Row r : rows)
		{
			key.append('|').append(r.title).append(r.detail).append(r.hint).append(Math.round(r.progress * 1000)).append(r.done)
				.append(r.parent).append(r.partsDone).append('/').append(r.partsTotal).append(r.pinned);
		}
		key.append('|').append(extras.dailiesOn).append(extras.farmOn)
			.append(extras.hiddenRegions).append(extras.allRegions).append(extras.pins).append(extras.favourites);
		key.append(extras.latest);
		for (GoalsPanel.DailyView d : extras.dailies)
		{
			key.append('|').append(d.id).append(d.status);
		}
		for (Routines.Board b : extras.boards)
		{
			key.append('|').append(b.id).append(b.name).append(b.size);
			for (Routines.Tile t : b.tiles)
			{
				key.append(t == null ? "-" : t.label + t.itemId + t.skill + t.done);
			}
		}
		for (GoalsPanel.Region r : extras.regions)
		{
			key.append('|').append(r.name).append(r.summary);
			r.patches.forEach(p -> key.append(p.crop).append(p.status).append(p.travel));
		}
		for (GoalsPanel.PatchView p : extras.patches)
		{
			key.append('|').append(p.id).append(p.status).append(p.state).append(Math.round(p.progress * 100));
		}
		if (extras.contract != null)
		{
			FarmGroups.ContractView c = extras.contract;
			key.append('|').append(c.title).append(c.value).append(c.sub).append(c.itemId).append(Math.round(c.progress * 100));
		}
		for (GoalsPanel.Row r : rows)
		{
			key.append(r.tag);
		}
		if (key.toString().equals(shown))
		{
			return;
		}
		shown = key.toString();
		SwingUtilities.invokeLater(() -> panel.show(title, message, rows, extras));
	}
}
