package com.nibtracker;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.LineMetrics;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import net.runelite.api.Skill;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SkillIconManager;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.LinkBrowser;
import net.runelite.http.api.item.ItemPrice;

/**
 * The side panel: a first page with what to do next (HomePage), and the pages behind its four numbers: Farming, Daily tasks,
 * Goals and Bingo. Clicking a goal opens it in the Nib Tracker web app. Swing thread only.
 */
class GoalsPanel extends PluginPanel
{
	/** One goal to show. progress is 0..1, or -1 for a yes/no goal. */
	static final class Row
	{
		final String id;
		final String category;
		final String title;
		final String detail;
		final String hint;
		final double progress;
		final boolean done;
		final int points;
		final Skill skill;
		final String item;
		final int fallbackItem;
		final String link;
		/* The item's id when the web app sent one (works for untradeable items), else 0 and the name is searched. */
		int itemId;
		/* The main goal this is part of (or empty); whether the web app already counts it done; for a main goal, its
		   parts done and in total as the web app counted them. */
		String parent = "";
		boolean serverDone;
		int partsDone;
		int partsTotal;
		/* Shown under its goal but not a part of it (the current Slayer task); and whether it's shown on the game screen. */
		boolean extra;
		boolean pinned;
		/* What the view's sub-filter matches (a combat achievement or diary tier, a quest's state), or empty. */
		String tag = "";
		/* A one-line description (a combat achievement's task) and how to get there, for the game screen's hover text. */
		String info = "";
		String travel = "";

		Row(String id, String category, String title, String detail, String hint, double progress, boolean done, int points,
			Skill skill, String item, int fallbackItem, String link)
		{
			this.id = id;
			this.category = category;
			this.title = title;
			this.detail = detail;
			this.hint = hint;
			this.progress = progress;
			this.done = done;
			this.points = points;
			this.skill = skill;
			this.item = item;
			this.fallbackItem = fallbackItem;
			this.link = link;
		}
	}

	/**
	 * One row as the panel draws it, the same shape on every page: an icon, the title (wrapping) with its value on the right,
	 * a quieter line under it with ★ / ▣ on its right, and a bar along the bottom (progress >= 0).
	 */
	static final class Card
	{
		/* Its favourite id and the tab that favourite is saved under (null: no ★), and its game-screen pin (null: no ▣). */
		String id = "";
		String favTab;
		String pinId;
		/* Puts the row's real icon in its slot (a goal's skill or item, a crop, a daily task's item); null leaves it empty. */
		Consumer<JLabel> icon;
		String title = "";
		Color titleColour = Look.FG;
		String value = "";
		Color valueColour = Look.FG_2;
		/* A ✓ before the value: done, or ready to act on. */
		boolean check;
		double progress = -1;
		boolean barDone;
		/* The bar's colour, or null for the usual (gold, green when done). */
		Color barColour;
		String sub = "";
		Color subColour = Look.MUTED;
		/* A main goal's "Show skills · 19 of 23 done" line under its second line, and what clicking it does. */
		String parts;
		Runnable partsToggle;
		String tooltip;
		boolean fav;
		boolean pinned;
		JPopupMenu menu;
		Runnable click;
		int iconSize = ICON;
		/* A › on the right when it opens a page, or whether it's folded; null for neither. */
		Look.Mark chevron;
		/* No tile of its own: it sits on a card. */
		boolean bare;
	}

	private static final String COMPLETED = "Completed";
	/* The pages: the first one, and the ones behind its four numbers. RUN is one farm run's patches. */
	static final String HOME = "Nib Tracker";
	static final String GOALS = "Goals";
	static final String DAILIES = "Daily tasks";
	static final String FARMING = "Farming";
	static final String BINGO = "Bingo";
	private static final String RUN = "Farm run";
	private static final String ALL = "All";
	/* The goals page's kinds. Quests and achievement diaries share one, each under its own sub-heading. */
	private static final String STARRED = "Favourites";
	private static final String QUESTS_DIARIES = "Quests & diaries";
	private static final List<String> QUESTS_DIARIES_PARTS = Arrays.asList("Quests", "Achievement diaries");
	private static final List<String> KINDS = Arrays.asList(ALL, STARRED, "Skills", QUESTS_DIARIES, "Bosses", "Collection log", "Combat achievements");
	/* The Farming tab's group chips, in order, before its kind chips (Favourites is drawn with a ★ in front). */
	private static final String ALL_PATCHES = "All patches";
	private static final String FAVOURITES = "Favourites";
	/* The favourites stop by stop, in the order of one run over every kind of patch. */
	private static final String RUN_ORDER = "Run order";
	private static final String SPECIAL = "Special";
	private static final String ALL_TREES = "All trees";
	private static final String CONTRACT = "Farming contract";
	/* After the kind chips: whether each spirit tree spot has a tree (never a farm timer). */
	private static final String SPIRIT_TREES = "Spirit trees";
	private static final List<String> FARM_GROUPS = Arrays.asList(ALL_PATCHES, FAVOURITES, RUN_ORDER, SPECIAL, ALL_TREES, CONTRACT);
	/* Sub-filter values in the order they're offered. */
	private static final List<String> TAG_ORDER = Arrays.asList("Easy", "Medium", "Hard", "Elite", "Master", "Grandmaster", "Not started", "In progress");
	static final BufferedImage LOGO = ImageUtil.loadImageResource(GoalsPanel.class, "goals_icon.png");
	/* The combat achievements book, as Nib Tracker shows it (OSRS Wiki's Combat achievements detail image, made small). */
	static final BufferedImage CA_BOOK = ImageUtil.loadImageResource(GoalsPanel.class, "combat_achievements.png");
	/* What hangs off a main goal (its parts) sits this far in. */
	private static final int CHILD_INDENT = 24;
	/* A value longer than this goes on a row's second line (the contract's "Ready · then see Jane..."). */
	private static final int SHORT_VALUE = 12;
	/* As does one wider than this beside a row's title, in pixels. */
	private static final int WIDE_VALUE = 68;
	/* How many goals a list shows before "Show the other N": hundreds of rows make the panel slow to draw. */
	private static final int MANY = 40;

	/* The bingo board's own colours. */
	private static final Color BOARD_GOLD = new Color(0xD6B56E), BOARD_EDGE = new Color(0x967638), BOARD_CREAM = new Color(0xECE9E2);
	private static final int SIDE = 8;
	/* What a row has across. Not WIDTH, which means something else inside a Swing component. */
	static final int ROOM = PluginPanel.PANEL_WIDTH - 2 * SIDE;
	private static final int ICON = 24;
	private static final int CHILD_ICON = 18;
	/* ★ and ▣ side by side. */
	private static final int GLYPHS = 30;
	/* The text column beside a row's icon: less the row's padding, the icon and the gap after it; and a child row's. */
	private static final int TEXT = ROOM - 20 - ICON - 9;
	private static final int CHILD_TEXT = ROOM - CHILD_INDENT - 10 - CHILD_ICON - 9;

	private final ItemManager itemManager;
	private final SkillIconManager skillIcons;
	private final Map<String, Icon> icons = new HashMap<>();
	/* Sections folded away (Completed starts folded), and main goals showing their parts. */
	private final Set<String> collapsed = new HashSet<>(Collections.singleton(COMPLETED));
	private final Set<String> expanded = new HashSet<>();
	/* Called with a goal's id when it's put on or taken off the game screen. */
	private Consumer<String> onPin = id -> { };
	/* Called with a row's home tab and its id when its ★ is clicked. */
	private BiConsumer<String, String> onFavourite = (tab, id) -> { };
	/* Called with a daily task's id when it's ticked off, and with a region when it's shown or hidden. */
	private Consumer<String> onDailyDone = id -> { };
	private Consumer<String> onRegion = region -> { };
	/* Called by the Farming picker's Done: every hidden region at once, or a tab's favourites in order. */
	private Consumer<Set<String>> onRegionsSet = hidden -> { };
	private BiConsumer<String, List<String>> onFavouritesSet = (tab, ids) -> { };
	/* Called with Overview's section order when a heading is dragged or moved. */
	private Consumer<List<String>> onOverviewOrder = order -> { };
	private Runnable onHideTip = () -> { };
	/* Overview's headings by section, in list order, for working out where a dragged one is dropped; the heading marked
	   as the drop target and its own border; and whether a release just ended a drag (so it doesn't fold the section). */
	private final Map<String, JComponent> overviewHeaders = new LinkedHashMap<>();
	private JComponent dropMark;
	private Border dropMarkBorder;
	private boolean justDragged;
	/* The Farming picker: the chip it's open on (null when shut), what's ticked, and the row last clicked for shift-click.
	   It lives here until Done, so the redraws while it's open (timers, a new feed) don't close it or lose the ticks. */
	private String picking;
	private final Set<String> picked = new LinkedHashSet<>();
	private String pickAnchor;
	/* The page open, the chip picked on each page that has them, and the farm run open on the RUN page. */
	private String view = HOME;
	private final Map<String, String> filter = new HashMap<>();
	private String runKey = "";
	private String runName = "";
	private final HomePage home = new HomePage(this);
	/* The header, stacked again on each show from what the page has. */
	private final JPanel top = new JPanel(new DynamicGridLayout(0, 1, 0, 4));
	/* What was sent from the website, or null while that's switched off (see showSends). */
	private SiteSends.Shown sent;
	private Runnable onCheckSends = () -> { };
	private Runnable onClearRoute = () -> { };
	private Runnable onOpenSetup = () -> { };
	private Runnable onOpenBank = () -> { };
	private final JPanel list = new JPanel(new DynamicGridLayout(0, 1, 0, 4));

	private String lastTitle;
	private String lastMessage;
	private List<Row> lastRows = new ArrayList<>();
	private Extras lastExtras = new Extras();

	GoalsPanel(ItemManager itemManager, SkillIconManager skillIcons)
	{
		this.itemManager = itemManager;
		this.skillIcons = skillIcons;
		setBorder(new EmptyBorder(6, SIDE, 12, SIDE));
		setLayout(new BorderLayout(0, 4));
		// The scrollbar always shows, so the panel keeps its width when a tab is short enough not to need it (it
		// appearing and going made everything shift sideways when switching between pages).
		JScrollPane scroll = getScrollPane();
		if (scroll != null)
		{
			scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS);
		}

		add(top, BorderLayout.NORTH);
		add(list, BorderLayout.CENTER);
		show(HOME, "Log in with Sync to Nib Tracker on to see your goals here.", new ArrayList<>(), new Extras());
	}

	void show(String title, String message, List<Row> rows, Extras extras)
	{
		lastTitle = title;
		lastMessage = message;
		lastRows = rows;
		lastExtras = extras;
		GoalLayout.Layout layout = GoalLayout.of(rows);
		top.removeAll();
		list.removeAll();
		top.add(new Header(HOME.equals(view) ? title : view));
		if (sent != null && !sent.note.isEmpty())
		{
			top.add(note(sent.note));
		}
		if (message != null)
		{
			top.add(new Wrap(message, Look.BODY, Look.FG_2, ROOM - 4, 0));
		}
		switch (view)
		{
			case GOALS:
				goalsView(layout, extras);
				break;
			case BINGO:
				bingoView(extras);
				break;
			case DAILIES:
				dailiesView(extras);
				break;
			case FARMING:
				farmingPage(extras);
				break;
			case RUN:
				runView(extras);
				break;
			default:
				if (message != null && rows.isEmpty() && extras.dailies.isEmpty() && extras.patches.isEmpty() && extras.boards.isEmpty())
				{
					// Not linked or not logged in: four empty numbers would say nothing.
					list.add(Press.button("Open Nib Tracker", Look.Mark.SITE, 30, () -> LinkBrowser.browse(NibTrackerApi.SITE)));
				}
				else
				{
					home.parts(layout, extras, sent).forEach(list::add);
				}
		}
		// The chips above the list change height too, so the whole panel is laid out and painted again; repainting only the
		// list left old chips drawn over the goals.
		revalidate();
		repaint();
	}

	/** Opens a page from its top, not wherever the last one was scrolled to. */
	void open(String page)
	{
		view = page;
		picking = null;
		redraw();
		JScrollPane scroll = getScrollPane();
		if (scroll != null)
		{
			scroll.getVerticalScrollBar().setValue(0);
		}
	}

	/** Opens one farm run's patches. */
	void openRun(String key, String name)
	{
		runKey = key;
		runName = name;
		open(RUN);
	}

	boolean underMouse()
	{
		return isShowing() && getMousePosition(true) != null;
	}

	/** The page's name (with the way back, on any but the first), and on the right what to look for and where to go on the website. */
	private final class Header extends JPanel
	{
		Header(String title)
		{
			super(new BorderLayout());
			setOpaque(false);
			boolean back = !HOME.equals(view);
			Press name = new Press(30, Look.BUTTON_RADIUS, back ? () -> open(HOME) : null)
			{
				@Override
				void draw(Graphics2D g, int w, int h)
				{
					if (back)
					{
						Look.mark(g, Look.Mark.BACK, 0, 9, hovered ? Look.FLAME : Look.ACCENT);
					}
					int x = back ? 16 : 2;
					Look.text(g, Look.HEAD, Look.FG, Look.cut(Look.HEAD, title, w - x - 4), x, 20);
				}
			};
			name.setToolTipText(back ? "Back" : null);
			add(name, BorderLayout.CENTER);
			JPanel marks = new JPanel(new GridLayout(1, 0));
			marks.setOpaque(false);
			if (sent != null)
			{
				marks.add(markButton(Look.Mark.SYNC, "Look for a place, farm run or gear setup you just sent", () -> onCheckSends.run()));
			}
			marks.add(markButton(Look.Mark.SITE, "Open Nib Tracker", () -> LinkBrowser.browse(NibTrackerApi.SITE)));
			add(marks, BorderLayout.EAST);
		}
	}

	private static JComponent markButton(Look.Mark mark, String tip, Runnable run)
	{
		Press p = new Press(30, Look.BUTTON_RADIUS, run)
		{
			@Override
			void draw(Graphics2D g, int w, int h)
			{
				Look.mark(g, mark, (w - 12) / 2.0, (h - 12) / 2.0, hovered ? Look.FG : Look.MUTED);
			}
		};
		p.setPreferredSize(new Dimension(24, 30));
		p.setToolTipText(tip);
		return p;
	}

	void onSends(Runnable check, Runnable clearRoute, Runnable openSetup, Runnable openBank)
	{
		onCheckSends = check;
		onClearRoute = clearRoute;
		onOpenSetup = openSetup;
		onOpenBank = openBank;
	}

	/** What the player sent from the website and how far along it they are, or null while that's switched off. */
	void showSends(SiteSends.Shown shown)
	{
		sent = shown;
		redraw();
	}

	void clearRoute()
	{
		onClearRoute.run();
	}

	void openSetup()
	{
		onOpenSetup.run();
	}

	void openBank()
	{
		onOpenBank.run();
	}

	/**
	 * The Farming tab's kind chips, sorted: each patch kind's label once, leaving out tree kinds (All trees has them) and
	 * any label a group chip already uses.
	 */
	static List<String> kindChips(List<PatchView> patches)
	{
		List<String> kinds = new ArrayList<>();
		for (PatchView p : patches)
		{
			if (!p.kindLabel.isEmpty() && !FarmGroups.tree(p.kind) && !kinds.contains(p.kindLabel) && !FARM_GROUPS.contains(p.kindLabel)
				&& !SPIRIT_TREES.equals(p.kindLabel))
			{
				kinds.add(p.kindLabel);
			}
		}
		kinds.sort(String::compareTo);
		return kinds;
	}

	void redraw()
	{
		show(lastTitle, lastMessage, lastRows, lastExtras);
	}

	/** The goals page: a chip for each kind of goal, then the ones picked. */
	private void goalsView(GoalLayout.Layout layout, Extras extras)
	{
		String kind = filter.getOrDefault(GOALS, ALL);
		JPanel chips = new JPanel(new GridLayout(1, KINDS.size(), 3, 0));
		chips.setOpaque(false);
		for (String k : KINDS)
		{
			Chip c = new Chip(ALL.equals(k) ? ALL : null, k.equals(kind), () -> {
				filter.put(GOALS, k);
				redraw();
			});
			kindIcon(k, c::picture);
			c.setToolTipText(ALL.equals(k) ? "All goals" : k);
			chips.add(c);
		}
		top.add(chips);
		if (STARRED.equals(kind))
		{
			starredView(layout, extras);
			return;
		}
		List<String> categories = QUESTS_DIARIES.equals(kind) ? QUESTS_DIARIES_PARTS : ALL.equals(kind) ? Collections.emptyList() : Collections.singletonList(kind);
		int done = 0, all = 0;
		for (GoalLayout.Group g : layout.completed)
		{
			done += categories.isEmpty() || categories.contains(g.main.category) ? 1 : 0;
		}
		for (Map.Entry<String, List<GoalLayout.Group>> e : layout.sections.entrySet())
		{
			all += categories.isEmpty() || categories.contains(e.getKey()) ? e.getValue().size() : 0;
		}
		all += done;
		String title = (ALL.equals(kind) ? "All goals" : kind) + (all == 0 ? "" : ", " + done + " of " + all + " done");
		if (categories.isEmpty())
		{
			top.add(head(title, null, null));
			allGoals(layout);
			return;
		}
		categoryView(categories, layout, title);
	}

	/** Every goal, the furthest along first, after the Slayer task. */
	private void allGoals(GoalLayout.Layout layout)
	{
		Row task = slayerTask();
		if (task != null)
		{
			list.add(card(goalCard(task, task.progress, task.detail)));
		}
		List<GoalLayout.Group> open = new ArrayList<>();
		layout.sections.values().forEach(open::addAll);
		open.sort(Comparator.comparing(g -> -g.progress()));
		groups(ALL, open);
		completed(layout.completed);
		if (open.isEmpty() && layout.completed.isEmpty() && task == null)
		{
			list.add(note("Nothing here yet."));
		}
	}

	/** Goals one under the other; past the first {@link #MANY}, a button for the rest. */
	private void groups(String key, List<GoalLayout.Group> groups)
	{
		String more = "more:" + key;
		boolean cut = groups.size() > MANY && !expanded.contains(more);
		groups.stream().limit(cut ? MANY : groups.size()).forEach(this::group);
		if (cut)
		{
			list.add(Press.button("Show the other " + (groups.size() - MANY), null, 26, () -> {
				expanded.add(more);
				redraw();
			}));
		}
	}

	private void completed(List<GoalLayout.Group> done)
	{
		if (!done.isEmpty())
		{
			list.add(sectionHeader(COMPLETED, done.size()));
			if (!collapsed.contains(COMPLETED))
			{
				groups(COMPLETED, done);
			}
		}
	}

	private void kindIcon(String kind, Consumer<Icon> set)
	{
		if (ALL.equals(kind))
		{
			return;
		}
		if (STARRED.equals(kind))
		{
			set.accept(new Glyph(true, true));
		}
		else if ("Combat achievements".equals(kind))
		{
			set.accept(new ImageIcon(fitTo(CA_BOOK, 19)));
		}
		else if ("Bosses".equals(kind))
		{
			set.accept(skillIcon(Skill.SLAYER, 19));
		}
		else
		{
			itemIcon(fallbackItem(QUESTS_DIARIES.equals(kind) ? "Quests" : kind), 19, set);
		}
	}

	/** Only what's been starred on each page, under the same headings; a heading with none doesn't show. */
	private void starredView(GoalLayout.Layout layout, Extras extras)
	{
		boolean any = false;
		List<String> order = extras.overviewOrder.isEmpty() ? GoalLayout.overviewOrder("") : extras.overviewOrder;
		overviewHeaders.clear();
		for (String s : order)
		{
			int before = list.getComponentCount();
			GoalLayout.Picks picks = GoalLayout.favourites(layout.sections.getOrDefault(s, Collections.emptyList()), extras.favourites);
			Row task = slayerTask();
			if (task != null && s.equals(task.category) && favourites(s).contains(task.id))
			{
				picks.rows.add(0, task);
			}
			boolean shown = DAILIES.equals(s) ? dailies(extras, true) : FARMING.equals(s) ? farmingOverview(extras) : picksSection(s, picks);
			if (shown)
			{
				draggable((JComponent) list.getComponent(before), s, order);
			}
			any |= shown;
		}
		if (any && !extras.overviewTipHidden)
		{
			list.add(reorderTip(), 0);
		}
		any |= picksSection(COMPLETED, GoalLayout.favourites(layout.completed, extras.favourites));
		if (!any)
		{
			list.add(note("Star things on any page to see them here."));
		}
	}

	private void dailiesView(Extras extras)
	{
		if (!extras.dailiesOn || extras.dailies.isEmpty())
		{
			list.add(note(extras.dailiesOn ? "No daily tasks yet. Switch some on in Nib Tracker."
				: "Turn on Daily tasks in the panel in this plugin's settings."));
			return;
		}
		filters(DAILIES, Arrays.asList(ALL, "Due", "Done"));
		dailies(extras, false);
	}

	private void farmingPage(Extras extras)
	{
		// Farm data or a contract: the contract row works with the website closed.
		if (!extras.farmOn || extras.allRegions.isEmpty() && extras.contract == null)
		{
			list.add(note(extras.farmOn ? "No farm timers yet. They come from RuneLite's Time Tracking plugin."
				: "Turn on Farming in the panel in this plugin's settings."));
			return;
		}
		// The groups first, then one chip per kind of patch you have a timer on (Herbs, Hespori...), each with its crop's icon.
		Map<String, Integer> kindIcons = new HashMap<>();
		for (PatchView p : extras.patches)
		{
			if (p.itemId > 0)
			{
				kindIcons.putIfAbsent(p.kindLabel, p.itemId);
			}
		}
		// Kinds with no crop to show yet (no Time Tracking data) use their own picture.
		for (PatchView p : extras.patches)
		{
			if (FarmGroups.kindIcon(p.kind) > 0)
			{
				kindIcons.putIfAbsent(p.kindLabel, FarmGroups.kindIcon(p.kind));
			}
		}
		List<String> chips = new ArrayList<>(FARM_GROUPS);
		chips.addAll(kindChips(extras.patches));
		if (!extras.allRegions.isEmpty() && !extras.spiritTrees.isEmpty())
		{
			chips.add(SPIRIT_TREES);
		}
		kindIcons.put(SPECIAL, ItemID.HESPORI_SEED);
		kindIcons.put(RUN_ORDER, ItemID.DRAMEN_STAFF);
		kindIcons.put(ALL_TREES, ItemID.MAGIC_LOGS);
		kindIcons.put(CONTRACT, extras.contract != null && extras.contract.itemId > 0 ? extras.contract.itemId : ItemID.SEED_BOX);
		kindIcons.put(SPIRIT_TREES, ItemID.PLANTPOT_SPIRIT_TREE_SAPLING);
		Map<String, Icon> fixed = new HashMap<>();
		fixed.put(ALL_PATCHES, farmingIcon(16));
		fixed.put(FAVOURITES, new Glyph(true, true));
		filters(FARMING, chips, kindIcons, fixed, farmDefault(extras));
		farmingView(extras);
	}

	/** One farm run's patches, ready first, each kind under its own heading. */
	private void runView(Extras extras)
	{
		List<PatchView> ps = new ArrayList<>();
		for (PatchView p : extras.patches)
		{
			if (runKey.equals(p.run))
			{
				ps.add(p);
			}
		}
		list.add(head(runName, null, null));
		if (ps.isEmpty())
		{
			list.add(note("Nothing planted for this run now."));
		}
		kindRows(extras, ps);
		list.add(Press.button("Plan this run on the website", Look.Mark.SITE, 30, () -> LinkBrowser.browse(NibTrackerApi.SITE + "/#farm")));
	}

	private void filters(String page, List<String> options)
	{
		filters(page, options, Collections.emptyMap(), Collections.emptyMap(), options.isEmpty() ? ALL : options.get(0));
	}

	/**
	 * A page's sub-filters (tiers, quest state, patch kinds...) as chips in a grid that wraps onto as many rows as it needs,
	 * so every option shows. Chips can carry an item icon (a crop for each patch kind) or a fixed one (the Farming skill, ★).
	 * The given default is shown until a chip is picked; it isn't saved, so it can follow the data.
	 */
	private void filters(String page, List<String> options, Map<String, Integer> iconItems, Map<String, Icon> fixedIcons, String byDefault)
	{
		String first = options.contains(byDefault) ? byDefault : options.isEmpty() ? ALL : options.get(0);
		String current = filter.getOrDefault(page, first);
		if (!options.contains(current))
		{
			current = first;
			filter.remove(page);
		}
		if (options.size() <= 1)
		{
			return;
		}
		// Three short chips to a row (All, Due, Done); two when any has an icon or a longer label (Not started, Elite...).
		boolean short3 = iconItems.isEmpty() && fixedIcons.isEmpty() && options.stream().allMatch(o -> o.length() <= 6);
		JPanel chips = new JPanel(new GridLayout(0, short3 ? 3 : 2, 4, 4));
		chips.setOpaque(false);
		for (String o : options)
		{
			Chip chip = new Chip(CONTRACT.equals(o) ? "Contract" : o, o.equals(current), () -> {
				picking = null;
				filter.put(page, o);
				redraw();
			});
			Integer item = iconItems.get(o);
			if (fixedIcons.get(o) != null)
			{
				chip.picture(fixedIcons.get(o));
			}
			else if (item != null && item > 0)
			{
				itemIcon(item, 16, chip::picture);
			}
			chips.add(chip);
		}
		top.add(chips);
	}

	/** A choice: its picture, its words or both, brighter and outlined when it's the one picked. */
	private static final class Chip extends Press
	{
		private final String text;
		private final boolean on;

		Chip(String text, boolean on, Runnable run)
		{
			super(28, Look.BUTTON_RADIUS, run);
			this.text = text;
			this.on = on;
		}

		@Override
		void draw(Graphics2D g, int w, int h)
		{
			Look.box(g, 0, 0, w, h, Look.BUTTON_RADIUS, on || hovered ? Look.TILE_HI : null, on ? Look.LINE_HI : Look.LINE);
			int icon = picture == null ? 0 : picture.getIconWidth(), gap = picture == null || text == null ? 0 : 5;
			String shown = text == null ? "" : Look.cut(Look.SMALL, text, w - 10 - icon - gap);
			double x = (w - icon - gap - Look.width(Look.SMALL, shown)) / 2;
			if (picture != null)
			{
				Composite before = g.getComposite();
				g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, on ? 1 : .75f));
				picture.paintIcon(this, g, (int) Math.round(x), (h - picture.getIconHeight()) / 2);
				g.setComposite(before);
			}
			Look.text(g, Look.SMALL, on ? Look.FG : Look.MUTED, shown, x + icon + gap, h / 2.0 + 4);
		}
	}

	/** One kind of goal on its own, filtered by tier or state where that applies. */
	private void categoryView(List<String> categories, GoalLayout.Layout layout, String title)
	{
		List<GoalLayout.Group> open = new ArrayList<>();
		categories.forEach(c -> open.addAll(layout.sections.getOrDefault(c, Collections.emptyList())));
		List<GoalLayout.Group> finished = new ArrayList<>();
		for (GoalLayout.Group g : layout.completed)
		{
			if (categories.contains(g.main.category))
			{
				finished.add(g);
			}
		}
		List<String> tags = new ArrayList<>();
		tags.add(ALL);
		for (String t : TAG_ORDER)
		{
			if (open.stream().anyMatch(g -> t.equals(g.main.tag)) || finished.stream().anyMatch(g -> t.equals(g.main.tag)))
			{
				tags.add(t);
			}
		}
		String page = GOALS + ":" + categories.get(0);
		filters(page, tags);
		top.add(head(title, null, null));
		String f = filter.getOrDefault(page, ALL);
		// Skills starts with the current Slayer task, a row of its own above the skills.
		Row task = categories.contains("Skills") ? slayerTask() : null;
		if (task != null)
		{
			list.add(card(goalCard(task, task.progress, task.detail)));
		}
		// A shared page (Quests & diaries) puts each kind under its own sub-heading.
		for (String c : categories)
		{
			List<GoalLayout.Group> shown = new ArrayList<>();
			for (GoalLayout.Group g : open)
			{
				if (c.equals(g.main.category) && (ALL.equals(f) || f.equals(g.main.tag)))
				{
					shown.add(g);
				}
			}
			if (categories.size() > 1 && !shown.isEmpty())
			{
				list.add(subHeader(c, shown.size()));
			}
			groups(c, shown);
		}
		List<GoalLayout.Group> shownDone = new ArrayList<>();
		for (GoalLayout.Group g : finished)
		{
			if (ALL.equals(f) || f.equals(g.main.tag))
			{
				shownDone.add(g);
			}
		}
		completed(shownDone);
		if (open.isEmpty() && shownDone.isEmpty() && task == null)
		{
			list.add(note("Nothing here yet."));
		}
	}

	/** The current Slayer task's row, or null with no task. It isn't a goal, so GoalLayout leaves it out. */
	private Row slayerTask()
	{
		return lastRows.stream().filter(r -> GoalTracker.SLAYER_TASK.equals(r.id)).findFirst().orElse(null);
	}

	/** Daily tasks and farm timers for the panel, worked out by GoalTracker. */
	static final class Extras
	{
		boolean dailiesOn;
		boolean farmOn;
		boolean dailiesPinned;
		boolean farmPinned;
		final List<DailyView> dailies = new ArrayList<>();
		/* Shown regions in order (soonest first) with their patches, and every patch on its own, hidden regions' too
		   (hiding is for All patches only), ready first. */
		final List<Region> regions = new ArrayList<>();
		final List<PatchView> patches = new ArrayList<>();
		/* Every region with a timer, shown or not, for the All patches picker. */
		final List<String> allRegions = new ArrayList<>();
		final Set<String> hiddenRegions = new HashSet<>();
		/* The Farming Guild contract row, or null when there's neither farm data nor a contract. */
		FarmGroups.ContractView contract;
		/* Each tab's favourite row ids, and everything on the game screen (goal ids, "daily:<id>", group pins). */
		final Map<String, Set<String>> favourites = new HashMap<>();
		final Set<String> pins = new HashSet<>();
		/* Each spirit tree spot and whether a tree is planted there, worked out here; empty when farming is not. */
		final List<PatchPredictor.SpiritTree> spiritTrees = new ArrayList<>();
		/* The stops of the one run over every kind of patch, by number; and whether Overview lists favourite patches by
		   those stops rather than by kind (the plugin setting). */
		final Map<Integer, StopView> stops = new HashMap<>();
		boolean favouritesByRun;
		/* Overview's sections, top to bottom (see GoalLayout.overviewOrder), and whether its tip on reordering them is hidden. */
		final List<String> overviewOrder = new ArrayList<>();
		boolean overviewTipHidden;
		/* The player's live bingo boards (see Routines.bingo). */
		final List<Routines.Board> boards = new ArrayList<>();
		/* The patches as the runs they're done in, and the open goals' ids (the Slayer task's too), the latest to move first. */
		final List<PatchGroups.Group> farmGroups = new ArrayList<>();
		final List<String> latest = new ArrayList<>();
	}

	/**
	 * Bingo: each live board under its name and how many tiles are done, as a grid of its tiles' pictures. A done tile
	 * is outlined with a ✓; the rest are dimmed. Hover a tile for what it asks; click to open the board in Nib Tracker.
	 */
	private void bingoView(Extras x)
	{
		if (x.boards.isEmpty())
		{
			list.add(note("No live bingo board. Make one or join a group's board in Nib Tracker."));
			list.add(Press.button("Open Bingo in Nib Tracker", Look.Mark.SITE, 30, () -> LinkBrowser.browse(NibTrackerApi.SITE + "/#bingo")));
			return;
		}
		for (Routines.Board b : x.boards)
		{
			String key = "bingo:" + b.id;
			int done = 0, tiles = 0;
			for (Routines.Tile t : b.tiles)
			{
				tiles += t == null ? 0 : 1;
				done += t != null && t.done ? 1 : 0;
			}
			list.add(sectionHeader(key, b.name, done + " of " + tiles, null, null, false));
			if (collapsed.contains(key))
			{
				continue;
			}
			JPanel grid = new JPanel(new GridLayout(b.size, b.size, 3, 3));
			grid.setOpaque(false);
			for (Routines.Tile t : b.tiles)
			{
				grid.add(new BingoTile(t, b.size, b.id));
			}
			list.add(grid);
			list.add(note("Click a tile to open the board in Nib Tracker."));
		}
	}

	/**
	 * One bingo tile: a rounded square with the tile's picture in the middle (its item, or its skill for an XP tile),
	 * washed and ringed with a ✓ in the corner when done, dimmed when not. Empty slots stay blank.
	 */
	private final class BingoTile extends JComponent
	{
		private final Routines.Tile tile;
		private final int side;
		private Icon picture;

		BingoTile(Routines.Tile tile, int size, String boardId)
		{
			this.tile = tile;
			// The panel's width shared between the tiles and the 3px gaps, for a square tile at any board size.
			side = (ROOM - 3 * (size - 1)) / size;
			setPreferredSize(new Dimension(side, side));
			if (tile == null)
			{
				return;
			}
			int px = Math.max(12, Math.min(32, side - 6));
			if (!tile.skill.isEmpty())
			{
				Skill skill = skill(tile.skill);
				if (skill != null)
				{
					picture = new ImageIcon(fitTo(skillIcons.getSkillImage(skill, false), px));
				}
			}
			else if (tile.itemId > 0 && itemManager != null)
			{
				itemIcon(tile.itemId, px, i -> {
					picture = i;
					repaint();
				});
			}
			setToolTipText("<html>" + escape(tile.label) + (tile.done ? "<br>Done" : "") + "<br>Click to open the board in Nib Tracker</html>");
			setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			// Straight to this board; the bingo page when the board has no usable id.
			Press.onClick(this, () -> LinkBrowser.browse(NibTrackerApi.SITE + "/#bingo" + (boardId.isEmpty() ? "" : "/" + boardId)));
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			if (tile == null)
			{
				return;
			}
			Graphics2D g2 = (Graphics2D) g.create();
			Look.smooth(g2);
			int w = getWidth(), h = getHeight();
			Look.box(g2, 0, 0, w, h, 6, tile.done ? Look.WASH : Look.TILE, tile.done ? Look.ACCENT : null);
			if (picture != null)
			{
				if (!tile.done)
				{
					g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
				}
				picture.paintIcon(this, g2, (w - picture.getIconWidth()) / 2, (h - picture.getIconHeight()) / 2);
				g2.setComposite(AlphaComposite.SrcOver);
			}
			if (tile.done)
			{
				Look.tickDot(g2, w - 14, 2);
			}
			g2.dispose();
		}
	}

	/** A skill by its name in the feed ("Slayer", any case), or null for one this client doesn't know. */
	private static Skill skill(String name)
	{
		for (Skill s : Skill.values())
		{
			if (s.getName().equalsIgnoreCase(name))
			{
				return s;
			}
		}
		return null;
	}

	/** A stop in the one run over every kind of patch: its number, the place, and the teleport to use (null: all excluded). */
	static final class StopView
	{
		final int stop;
		final String place;
		final Routines.Tele tele;

		StopView(int stop, String place, Routines.Tele tele)
		{
			this.stop = stop;
			this.place = place;
			this.tele = tele;
		}
	}

	static final class DailyView
	{
		final String id;
		final String label;
		final String status;
		final String how;
		final boolean due;
		/* Its icon item (see DailySignals.icon). */
		final int itemId;

		DailyView(String id, String label, String status, String how, boolean due, int itemId)
		{
			this.id = id;
			this.label = label;
			this.status = status;
			this.how = how;
			this.due = due;
			this.itemId = itemId;
		}
	}

	static final class PatchView
	{
		final String region;
		final String crop;
		final String type;
		final String status;
		final String travel;
		final String travelHow;
		final boolean ready;
		final int itemId;
		/* Its kind's label (Herbs), its stop in the run order (0 = not planned), and the teleport's kind and item. */
		String kindLabel = "";
		int order;
		/* Its stop in the one run over every kind of patch (see StopView), 0 when it has none. */
		int stop;
		String travelCat = "";
		String travelItem = "";
		/* Which patch (region|name|kind, its ★ and ▣ id), its name in the region, its kind key (herb, hardwood...), its
		   state (empty, growing, ready, diseased, dead, unknown), growth 0..1 (-1 unknown), and whether it's diseased or dead. */
		String id = "";
		String name = "";
		String kind = "";
		String run = "";
		String state = "";
		double progress = -1;
		boolean attention;

		PatchView(String region, String crop, String type, String status, String travel, String travelHow, boolean ready, int itemId)
		{
			this.region = region;
			this.crop = crop;
			this.type = type;
			this.status = status;
			this.travel = travel;
			this.travelHow = travelHow;
			this.ready = ready;
			this.itemId = itemId;
		}
	}

	static final class Region
	{
		final String name;
		final String summary;
		final boolean anyReady;
		final List<PatchView> patches = new ArrayList<>();

		Region(String name, String summary, boolean anyReady)
		{
			this.name = name;
			this.summary = summary;
			this.anyReady = anyReady;
		}
	}

	/**
	 * Daily tasks: due ones first, each with its status; right-click to tick one off or put them on screen. In Overview,
	 * only the favourite ones, and nothing when there are none. True when anything was shown.
	 */
	private boolean dailies(Extras x, boolean overview)
	{
		if (!x.dailiesOn || x.dailies.isEmpty())
		{
			return false;
		}
		String f = overview ? ALL : filter.getOrDefault(DAILIES, ALL);
		List<DailyView> shown = x.dailies;
		if (overview)
		{
			shown = Favourites.only(x.dailies, d -> d.id, favourites(DAILIES));
			if (shown.isEmpty())
			{
				return false;
			}
			String pin = Favourites.groupPin(DAILIES);
			JComponent header = sectionHeader(DAILIES, DAILIES, String.valueOf(shown.stream().filter(d -> d.due).count()), null, pin, x.pins.contains(pin));
			header.setComponentPopupMenu(dailiesMenu(x, null));
			inheritMenu(header);
			list.add(header);
			if (collapsed.contains(DAILIES))
			{
				return true;
			}
		}
		for (DailyView d : shown)
		{
			if ("Due".equals(f) && !d.due || "Done".equals(f) && d.due)
			{
				continue;
			}
			list.add(card(dailyCard(x, d, overview)));
		}
		return true;
	}

	/** A daily task as a row: its item's icon, its status, how to do it (on its own tab), ★ and ▣ for just this task. */
	private Card dailyCard(Extras x, DailyView d, boolean overview)
	{
		Card c = new Card();
		c.id = d.id;
		c.favTab = DAILIES;
		c.pinId = Favourites.dailyPin(d.id);
		c.fav = favourites(DAILIES).contains(d.id);
		c.pinned = x.pins.contains(c.pinId);
		c.icon = l -> itemIcon(d.itemId, ICON, l::setIcon);
		c.title = d.label;
		c.value = d.status;
		c.valueColour = d.due ? Look.FLAME : Look.GOOD;
		c.sub = overview ? "" : d.how;
		c.tooltip = d.how.isEmpty() ? null : "<html>" + escape(d.label) + "<br>" + escape(d.how) + "</html>";
		c.menu = dailiesMenu(x, d);
		return c;
	}

	private Set<String> favourites(String tab)
	{
		return lastExtras.favourites.getOrDefault(tab, Collections.emptySet());
	}

	private JPopupMenu dailiesMenu(Extras x, DailyView d)
	{
		JPopupMenu m = new JPopupMenu();
		if (d != null && d.due)
		{
			m.add(item("Mark done", () -> onDailyDone.accept(d.id)));
		}
		m.add(item(x.dailiesPinned ? "Remove daily tasks from game screen" : "Show daily tasks on game screen", () -> onPin.accept(GoalTracker.DAILIES)));
		return m;
	}

	/** The Farming chip shown until one is picked: the contract when there's no farm data but a contract, else All patches. */
	private static String farmDefault(Extras x)
	{
		return x.allRegions.isEmpty() && x.contract != null ? CONTRACT : ALL_PATCHES;
	}

	/** Overview's Farming section: the tab's favourite patches and the contract, ready first. False (and nothing) when none. */
	private boolean farmingOverview(Extras x)
	{
		if (!x.farmOn)
		{
			return false;
		}
		Map<String, PatchView> byId = patchesById(x);
		List<String> shown = farmFavouriteIds(x, byId);
		if (shown.isEmpty())
		{
			return false;
		}
		String pin = Favourites.groupPin(FARMING);
		JComponent header = sectionHeader(FARMING, FARMING, String.valueOf(shown.size()), null, pin, x.pins.contains(pin));
		header.setComponentPopupMenu(farmMenu(x));
		inheritMenu(header);
		list.add(header);
		if (!collapsed.contains(FARMING))
		{
			farmFavouriteRows(x, byId, shown, x.favouritesByRun);
		}
		return true;
	}

	private static Map<String, PatchView> patchesById(Extras x)
	{
		Map<String, PatchView> byId = new HashMap<>();
		for (PatchView p : x.patches)
		{
			byId.putIfAbsent(p.id, p);
		}
		return byId;
	}

	/** The Farming tab's favourites that are there now (a patch with a timer, or the contract), in the order saved. */
	private List<String> farmFavouriteIds(Extras x, Map<String, PatchView> byId)
	{
		List<String> shown = new ArrayList<>();
		for (String id : favourites(FARMING))
		{
			if (FarmGroups.CONTRACT_ID.equals(id) ? x.contract != null : byId.containsKey(id))
			{
				shown.add(id);
			}
		}
		return shown;
	}

	/**
	 * Those favourites as rows: the contract first, then a sub-heading per kind of patch, ready first in each, or (byRun)
	 * a card per stop in run order.
	 */
	private void farmFavouriteRows(Extras x, Map<String, PatchView> byId, List<String> shown, boolean byRun)
	{
		List<PatchView> ps = new ArrayList<>();
		boolean contract = false;
		for (String id : shown)
		{
			if (!FarmGroups.CONTRACT_ID.equals(id))
			{
				ps.add(byId.get(id));
			}
			else if (byRun)
			{
				contract = true;
			}
			else
			{
				list.add(subHeader(CONTRACT, 1));
				list.add(card(contractCard(x)));
			}
		}
		if (byRun)
		{
			runStops(x, ps, contract);
		}
		else
		{
			kindRows(x, ps);
		}
	}

	/**
	 * Run order: the favourite patches stop by stop, in the order Nib Tracker plans one run over every kind of patch with
	 * your bank, each stop with its teleport (one you haven't excluded in the settings) and what's ready there.
	 */
	private void runOrderView(Extras x)
	{
		String key = "farm:" + RUN_ORDER;
		Map<String, PatchView> byId = patchesById(x);
		List<String> shown = farmFavouriteIds(x, byId);
		String pin = Favourites.groupPin(FARMING);
		list.add(sectionHeader(key, RUN_ORDER, String.valueOf(shown.size()), null, pin, x.pins.contains(pin)));
		if (collapsed.contains(key))
		{
			return;
		}
		if (shown.isEmpty())
		{
			list.add(note("Star patches in the other Farming views to plan a run with them."));
			return;
		}
		if (x.stops.isEmpty())
		{
			list.add(note("Open Nib Tracker to work out the run; until then each place is a stop."));
		}
		farmFavouriteRows(x, byId, shown, true);
	}

	/**
	 * Patches grouped by their stop, in run order; ones with no stop come last, a card per place, in name order. The
	 * contract, when it's a favourite, goes at the bottom of the Farming Guild's card (a card of its own at the end when
	 * no Farming Guild patch is).
	 */
	private void runStops(Extras x, List<PatchView> ps, boolean contract)
	{
		List<PatchView> sorted = new ArrayList<>(ps);
		sorted.sort(Comparator.comparingInt((PatchView p) -> p.stop > 0 ? p.stop : Integer.MAX_VALUE).thenComparing(p -> p.region));
		Map<String, List<PatchView>> stops = new LinkedHashMap<>();
		for (PatchView p : sorted)
		{
			stops.computeIfAbsent(p.stop > 0 ? "stop:" + p.stop : "place:" + p.region, k -> new ArrayList<>()).add(p);
		}
		boolean contractShown = !contract;
		for (List<PatchView> stop : stops.values())
		{
			boolean guild = !contractShown && FarmGroups.GUILD.equals(stop.get(0).region);
			contractShown |= guild;
			list.add(stopCard(x, x.stops.get(stop.get(0).stop), stop, guild));
		}
		if (!contractShown)
		{
			StopView guild = x.stops.values().stream().filter(v -> FarmGroups.GUILD.equals(v.place)).findFirst().orElse(null);
			list.add(stopCard(x, guild, Collections.emptyList(), true));
		}
	}

	/**
	 * A stop as one card: the teleport's icon, the place and how many are ready there, the teleport to use, then a line
	 * per patch (ready first) with its crop and time. Hover for how to use the teleport; right-click for the farming menu.
	 */
	private JComponent stopCard(Extras x, StopView s, List<PatchView> ps, boolean contract)
	{
		PatchView first = ps.isEmpty() ? null : ps.get(0);
		long ready = ps.stream().filter(p -> p.ready).count() + (contract && x.contract != null && x.contract.ready ? 1 : 0);
		boolean noTele = s != null && s.tele == null;
		String travel = s != null ? (noTele ? "" : s.tele.travel) : first != null ? first.travel : "";
		String how = s != null ? (noTele ? "" : s.tele.how) : first != null ? first.travelHow : "";
		Surface p = new Surface(false);
		p.setLayout(new BorderLayout(9, 0));
		p.setBorder(new EmptyBorder(8, 10, 8, 10));

		JLabel icon = new IconSlot(ICON);
		icon.setPreferredSize(new Dimension(ICON, ICON));
		icon.setHorizontalAlignment(SwingConstants.CENTER);
		icon.setVerticalAlignment(SwingConstants.TOP);
		if (s == null && first != null)
		{
			teleIcon(first.travelCat, first.travelItem, icon);
		}
		else if (!noTele)
		{
			teleIcon(s.tele.cat, s.tele.item, icon);
		}
		p.add(icon, BorderLayout.WEST);

		JPanel body = new JPanel(new DynamicGridLayout(0, 1, 0, 5));
		body.setOpaque(false);
		JLabel count = new JLabel(ready > 0 ? ready + " ready" : "");
		count.setFont(Look.VALUE);
		count.setForeground(Look.GOOD);
		if (ready > 0)
		{
			count.setIcon(new MarkIcon(Look.Mark.DONE, Look.GOOD));
			count.setIconTextGap(2);
		}
		JPanel line = new JPanel(new BorderLayout(6, 0));
		line.setOpaque(false);
		line.add(new Wrap(s != null ? s.place : first != null ? first.region : FarmGroups.GUILD, Look.TITLE, ready > 0 ? Look.FG : Look.FG_2, TEXT - count.getPreferredSize().width - 6, 2), BorderLayout.CENTER);
		line.add(count, BorderLayout.EAST);
		body.add(line);
		body.add(new Wrap(noTele ? "Every teleport here is one you skip" : travel.isEmpty() ? "No teleport known yet" : travel,
			Look.BODY, noTele ? Look.FLAME : Look.MUTED, TEXT, 0));
		for (PatchView v : FarmRows.readyFirst(ps, q -> q.ready))
		{
			body.add(stopPatch(v));
		}
		if (contract && x.contract != null)
		{
			body.add(contractLine(x.contract));
		}
		p.add(body, BorderLayout.CENTER);

		p.setToolTipText(how.isEmpty() ? null : "<html>" + escape(travel) + "<br><div style='width:180px'>" + escape(how) + "</div></html>");
		Card menu = new Card();
		menu.menu = farmMenu(x);
		p.setComponentPopupMenu(menu.menu);
		inheritMenu(p);
		p.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				p.hover(true);
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				p.hover(false);
			}
		});
		keys(p, menu, () -> { }, () -> { });
		return p;
	}

	/**
	 * The contract's line at the bottom of the Farming Guild's card: its crop's icon and what it asks for, then its state
	 * beside it, or under it when it's long ("Ready · then see Jane for a new contract").
	 */
	private JComponent contractLine(FarmGroups.ContractView v)
	{
		JPanel l = new JPanel(new BorderLayout(6, 0));
		l.setOpaque(false);
		JLabel icon = new IconSlot(16);
		icon.setPreferredSize(new Dimension(16, 16));
		icon.setVerticalAlignment(SwingConstants.TOP);
		cropIcon(v.itemId).accept(icon);
		Color colour = v.ready ? Look.GOOD : v.attention ? Look.BAD : Look.MUTED;
		int width = TEXT - 16 - 6;
		l.add(icon, BorderLayout.WEST);
		if (v.value.length() <= SHORT_VALUE)
		{
			JLabel status = new JLabel(v.value);
			status.setFont(Look.VALUE);
			status.setForeground(colour);
			status.setVerticalAlignment(SwingConstants.TOP);
			if (v.ready)
			{
				status.setIcon(new MarkIcon(Look.Mark.DONE, Look.GOOD));
				status.setIconTextGap(2);
			}
			l.add(new Wrap(v.title, Look.BODY, Look.FG_2, width - status.getPreferredSize().width - 6, 3), BorderLayout.CENTER);
			l.add(status, BorderLayout.EAST);
		}
		else
		{
			JPanel text = new JPanel(new DynamicGridLayout(0, 1, 0, 2));
			text.setOpaque(false);
			text.add(new Wrap(v.title, Look.BODY, Look.FG_2, width, 3));
			text.add(new Wrap(v.value, Look.VALUE, colour, width, 0));
			l.add(text, BorderLayout.CENTER);
		}
		return l;
	}

	/** A patch's line in a stop: its crop's icon and name, then ready (with a ✓) or its time; red when it needs you. */
	private JComponent stopPatch(PatchView v)
	{
		JPanel l = new JPanel(new BorderLayout(6, 0));
		l.setOpaque(false);
		JLabel icon = new IconSlot(16);
		icon.setPreferredSize(new Dimension(16, 16));
		cropIcon(v.itemId).accept(icon);
		JLabel status = new JLabel(v.status);
		status.setFont(Look.VALUE);
		status.setForeground(v.ready ? Look.GOOD : v.attention ? Look.BAD : Look.MUTED);
		if (v.ready)
		{
			status.setIcon(new MarkIcon(Look.Mark.DONE, Look.GOOD));
			status.setIconTextGap(2);
		}
		l.add(icon, BorderLayout.WEST);
		l.add(new Wrap(v.crop, Look.BODY, Look.FG_2, TEXT - 16 - 6 - status.getPreferredSize().width - 6, 1), BorderLayout.CENTER);
		l.add(status, BorderLayout.EAST);
		return l;
	}

	/** Patches under a sub-heading per kind (Herbs, Hardwood...), in name order, ready first in each. */
	private void kindRows(Extras x, List<PatchView> ps)
	{
		for (Map.Entry<String, List<PatchView>> e : byKind(ps).entrySet())
		{
			list.add(subHeader(e.getKey(), e.getValue().size()));
			for (PatchView p : FarmRows.readyFirst(e.getValue(), v -> v.ready))
			{
				list.add(card(patchCard(x, p)));
			}
		}
	}

	/** Patches by their kind's label (its key when it has none), labels in name order, each list in the order given. */
	static Map<String, List<PatchView>> byKind(List<PatchView> ps)
	{
		Map<String, List<PatchView>> groups = new TreeMap<>();
		for (PatchView p : ps)
		{
			groups.computeIfAbsent(p.kindLabel.isEmpty() ? p.kind : p.kindLabel, k -> new ArrayList<>()).add(p);
		}
		return groups;
	}

	/** The Farming tab: the view its chip picks. Ready rows come first in each. */
	private void farmingView(Extras x)
	{
		String f = filter.getOrDefault(FARMING, farmDefault(x));
		switch (f)
		{
			case ALL_PATCHES:
				allPatches(x);
				break;
			case FAVOURITES:
				farmFavourites(x);
				break;
			case SPECIAL:
				farmGroup(x, SPECIAL, Favourites.SPECIAL_PIN, FarmGroups::special, "No special patches with timers yet.");
				break;
			case ALL_TREES:
				farmGroup(x, ALL_TREES, Favourites.TREES_PIN, FarmGroups::tree, "No tree patches with timers yet.");
				break;
			case RUN_ORDER:
				runOrderView(x);
				break;
			case CONTRACT:
				if (x.contract != null)
				{
					list.add(card(contractCard(x)));
				}
				break;
			case SPIRIT_TREES:
				spiritTrees(x);
				break;
			default:
				kindView(x, f);
		}
	}

	/** Spirit trees: each spot and whether a tree is planted there; a green bar when grown, amber when diseased or dead, grey while growing. */
	private void spiritTrees(Extras x)
	{
		String key = "farm:" + SPIRIT_TREES;
		list.add(sectionHeader(key, SPIRIT_TREES, String.valueOf(x.spiritTrees.size()), null, null, false));
		if (collapsed.contains(key))
		{
			return;
		}
		for (PatchPredictor.SpiritTree t : x.spiritTrees)
		{
			boolean grown = "Grown".equals(t.state);
			boolean attention = "Diseased".equals(t.state) || "Dead".equals(t.state);
			Card c = new Card();
			c.icon = cropIcon(ItemID.PLANTPOT_SPIRIT_TREE_SAPLING);
			c.title = t.region;
			c.value = t.state;
			c.check = grown;
			c.valueColour = grown ? Look.GOOD : attention ? Look.FLAME : Look.MUTED;
			if (grown || attention)
			{
				c.progress = 1;
				c.barDone = grown;
				c.barColour = attention ? Look.FLAME : null;
			}
			else if ("Growing".equals(t.state) && t.progress >= 0)
			{
				c.progress = t.progress;
				c.barColour = Look.MUTED;
			}
			list.add(card(c));
		}
	}

	/** All patches: the shown regions folding open to their patches; "edit" opens the picker of which regions show. */
	private void allPatches(Extras x)
	{
		String key = "farm:" + ALL_PATCHES;
		boolean picker = ALL_PATCHES.equals(picking);
		Runnable edit = picker || x.allRegions.isEmpty() ? null : () -> {
			List<String> shown = new ArrayList<>(x.allRegions);
			shown.removeAll(x.hiddenRegions);
			openPicker(key, ALL_PATCHES, shown);
		};
		list.add(sectionHeader(key, ALL_PATCHES, String.valueOf(x.regions.size()), edit, GoalTracker.FARMING, x.farmPinned));
		if (collapsed.contains(key))
		{
			return;
		}
		if (picker)
		{
			picker(x.allRegions, x.allRegions, () -> onRegionsSet.accept(FarmRows.hiddenAfter(x.allRegions, x.hiddenRegions, picked)));
			return;
		}
		if (x.allRegions.isEmpty())
		{
			list.add(note("No farm timers from Nib Tracker yet."));
		}
		else if (x.regions.isEmpty())
		{
			list.add(note("Every region is hidden. Click edit to show some."));
		}
		regionRows(x);
	}

	/** Each shown region as a row that folds open to its patches, ready first. Right-click hides one region. */
	private void regionRows(Extras x)
	{
		for (Region r : x.regions)
		{
			String key = "farm:" + r.name;
			boolean open = expanded.contains(key);
			boolean attention = r.patches.stream().anyMatch(p -> p.attention);
			// The region's icon is its soonest patch's crop.
			Card row = simpleCard(r.patches.isEmpty() ? 0 : r.patches.get(0).itemId, r.name, r.summary,
				r.anyReady ? Look.GOOD : attention ? Look.BAD : Look.FG_2);
			row.chevron = open ? Look.Mark.OPEN : Look.Mark.NEXT;
			row.click = () -> {
				if (!expanded.remove(key))
				{
					expanded.add(key);
				}
				redraw();
			};
			JPopupMenu m = farmMenu(x);
			m.insert(item("Hide " + r.name, () -> onRegion.accept(r.name)), 0);
			String regionPin = Favourites.regionPin(r.name);
			m.insert(item(x.pins.contains(regionPin) ? "Remove from game screen" : "Show on game screen", () -> onPin.accept(regionPin)), 0);
			row.menu = m;
			list.add(card(row));
			if (open)
			{
				// Patches as cards like every other patch row, so each one reads the same wherever it's shown.
				for (PatchView p : FarmRows.readyFirst(r.patches, v -> v.ready))
				{
					list.add(card(patchCard(x, p)));
				}
			}
		}
	}

	/**
	 * ★ Favourites: the tab's favourite patches and the contract in the order saved (ready first), hidden regions
	 * included. "edit" opens the picker of every patch plus the contract; ▣ on the header puts the list on screen.
	 */
	private void farmFavourites(Extras x)
	{
		String key = "fav:" + FARMING;
		Set<String> favs = favourites(FARMING);
		Map<String, PatchView> byId = patchesById(x);
		List<String> shown = farmFavouriteIds(x, byId);
		boolean picker = FAVOURITES.equals(picking);
		String pin = Favourites.groupPin(FARMING);
		list.add(sectionHeader(key, FAVOURITES, String.valueOf(shown.size()),
			picker ? null : () -> openPicker(key, FAVOURITES, favs), pin, x.pins.contains(pin)));
		if (collapsed.contains(key))
		{
			return;
		}
		if (picker)
		{
			List<String> ids = new ArrayList<>();
			List<String> labels = new ArrayList<>();
			if (x.contract != null)
			{
				ids.add(FarmGroups.CONTRACT_ID);
				labels.add(x.contract.title);
			}
			List<PatchView> all = new ArrayList<>(x.patches);
			all.sort(Comparator.comparing((PatchView p) -> p.region).thenComparing(p -> p.crop));
			Set<String> seen = new HashSet<>(ids);
			for (PatchView p : all)
			{
				if (seen.add(p.id))
				{
					ids.add(p.id);
					labels.add(p.crop + " · " + FarmRows.sub(p.region, p.name, ""));
				}
			}
			picker(ids, labels, () -> onFavouritesSet.accept(FARMING, FarmRows.favouritesAfter(favs, ids, picked)));
			return;
		}
		if (shown.isEmpty())
		{
			list.add(note("No favourites yet. Use the star, or edit."));
			return;
		}
		farmFavouriteRows(x, byId, shown, false);
	}

	/** Special or All trees, under a heading per kind, ready first: hidden regions too (hiding is for All patches only). */
	private void farmGroup(Extras x, String name, String pin, Predicate<String> kinds, String none)
	{
		List<PatchView> ps = new ArrayList<>();
		for (PatchView p : x.patches)
		{
			if (kinds.test(p.kind))
			{
				ps.add(p);
			}
		}
		String key = "farm:" + name;
		list.add(sectionHeader(key, name, String.valueOf(ps.size()), null, pin, x.pins.contains(pin)));
		if (collapsed.contains(key))
		{
			return;
		}
		if (ps.isEmpty())
		{
			list.add(note(none));
			return;
		}
		kindRows(x, ps);
	}

	/** A small heading inside a group (one kind of patch), with its count; it doesn't fold. */
	private static JComponent subHeader(String name, int count)
	{
		return head(name + "  ·  " + count, null, null);
	}

	/** A quiet heading over some rows, with something to press on its right when there is one. */
	static JComponent head(String title, String link, Runnable run)
	{
		JPanel p = new JPanel(new BorderLayout(6, 0));
		p.setOpaque(false);
		p.setBorder(new EmptyBorder(6, 2, 2, 2));
		JLabel l = new JLabel(title);
		l.setFont(Look.SMALL);
		l.setForeground(Look.MUTED);
		l.setMinimumSize(new Dimension(0, 0));
		p.add(l, BorderLayout.CENTER);
		if (link != null)
		{
			p.add(link(link, run), BorderLayout.EAST);
		}
		return p;
	}

	private static JLabel link(String text, Runnable run)
	{
		JLabel l = new JLabel(text);
		l.setFont(Look.SMALL);
		l.setForeground(Look.ACCENT);
		l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		Press.onClick(l, run);
		return l;
	}

	/** A patch as a row: crop, status, growth bar, "region · name · travel"; green when ready, red when diseased or dead. */
	private Card patchCard(Extras x, PatchView p)
	{
		Card c = new Card();
		c.id = p.id;
		c.favTab = FARMING;
		c.pinId = Favourites.patchPin(p.id);
		c.fav = favourites(FARMING).contains(p.id);
		c.pinned = x.pins.contains(c.pinId);
		c.icon = cropIcon(p.itemId);
		c.title = p.crop;
		c.value = p.status;
		c.check = p.ready;
		c.valueColour = p.ready ? Look.GOOD : p.attention ? Look.BAD : Look.FG_2;
		c.progress = p.progress;
		c.barDone = p.ready;
		c.sub = FarmRows.sub(p.region, p.name, p.travel);
		c.tooltip = p.travelHow.isEmpty() ? null : "<html>" + escape(p.crop) + "<br><div style='width:180px'>" + escape(p.travelHow) + "</div></html>";
		return c;
	}

	/**
	 * The Farming Guild contract as a row, whatever crop it is now (its id never changes). A long value ("Ready · then see
	 * Jane for a new contract") goes on the second line, where it has room, and the title wraps rather than being cut.
	 */
	private Card contractCard(Extras x)
	{
		FarmGroups.ContractView v = x.contract;
		Card c = new Card();
		c.id = FarmGroups.CONTRACT_ID;
		c.favTab = FARMING;
		c.pinId = FarmGroups.CONTRACT_ID;
		c.fav = favourites(FARMING).contains(c.id);
		c.pinned = x.pins.contains(c.pinId);
		c.icon = cropIcon(v.itemId);
		c.title = v.title;
		Color state = v.ready ? Look.GOOD : v.attention ? Look.BAD : Look.FG_2;
		if (v.value.length() <= SHORT_VALUE)
		{
			c.value = v.value;
			c.check = v.ready;
			c.valueColour = state;
			c.sub = v.sub;
		}
		else
		{
			c.sub = v.sub.isEmpty() ? v.value : v.value + "  ·  " + v.sub;
			c.subColour = state;
		}
		c.progress = v.progress;
		c.barDone = v.ready;
		c.tooltip = "<html>" + escape(v.title) + "<br>" + escape(v.value) + (v.sub.isEmpty() ? "" : "<br>" + escape(v.sub)) + "</html>";
		return c;
	}

	/** A crop's icon in the row's slot, or the Farming skill's when the patch has no crop item (empty, unknown). */
	Consumer<JLabel> cropIcon(int itemId)
	{
		return itemId > 0 ? l -> itemIcon(itemId, ICON, l::setIcon) : l -> l.setIcon(farmingIcon(ICON));
	}

	Icon farmingIcon(int size)
	{
		return skillIcon(Skill.FARMING, size);
	}

	private Icon skillIcon(Skill skill, int size)
	{
		return icons.computeIfAbsent("skill:" + skill.name() + ":" + size, k -> new ImageIcon(fitTo(skillIcons.getSkillImage(skill, false), size)));
	}

	/** A place's picture: the boss's pet, else the icon of a goal named after it, else Nib Tracker's own. */
	void placeIcon(String place, int size, Consumer<Icon> set)
	{
		int boss = BossIcon.item(place);
		int item = boss > 0 ? boss : lastRows.stream().filter(r -> r.itemId > 0 && r.title.toLowerCase().contains(place.toLowerCase()))
			.map(r -> r.itemId).findFirst().orElse(0);
		if (item > 0)
		{
			itemIcon(item, size, set);
		}
		else
		{
			set.accept(new ImageIcon(fitTo(LOGO, size - 6)));
		}
	}

	private JPopupMenu farmMenu(Extras x)
	{
		JPopupMenu m = new JPopupMenu();
		m.add(item(x.farmPinned ? "Remove farming from game screen" : "Show farming on game screen", () -> onPin.accept(GoalTracker.FARMING)));
		return m;
	}

	/** Opens the picker on this chip's list with these ticked, unfolding its section. */
	private void openPicker(String key, String chip, Collection<String> ticked)
	{
		picking = chip;
		picked.clear();
		picked.addAll(ticked);
		pickAnchor = null;
		collapsed.remove(key);
		redraw();
	}

	/**
	 * The picker, inline under its header: Select all, Clear and Done, then a tick box per row. It stays open between
	 * clicks (no popup menu to close) and keeps its ticks in the panel until Done, which hands them on and shuts it.
	 * Shift-click ticks or unticks every row from the last one clicked.
	 */
	private void picker(List<String> ids, List<String> labels, Runnable done)
	{
		List<JCheckBox> boxes = new ArrayList<>();
		Runnable sync = () -> {
			for (int i = 0; i < boxes.size(); i++)
			{
				boxes.get(i).setSelected(picked.contains(ids.get(i)));
			}
		};
		JPanel bar = new JPanel(new GridLayout(1, 3, 4, 0));
		bar.setOpaque(false);
		bar.add(Press.button("Select all", null, 26, () -> {
			picked.addAll(ids);
			sync.run();
		}));
		bar.add(Press.button("Clear", null, 26, () -> {
			picked.removeAll(ids);
			sync.run();
		}));
		bar.add(Press.main("Done", () -> {
			done.run();
			picking = null;
			picked.clear();
			pickAnchor = null;
			redraw();
		}));
		list.add(bar);
		list.add(note("Shift-click ticks a range."));
		for (int i = 0; i < ids.size(); i++)
		{
			int index = i;
			JCheckBox box = new JCheckBox(labels.get(i), picked.contains(ids.get(i)));
			box.setFont(Look.BODY);
			box.setForeground(Look.FG);
			box.setOpaque(false);
			box.setFocusPainted(false);
			box.setBorder(new EmptyBorder(3, 6, 3, 6));
			box.setToolTipText(labels.get(i));
			box.addActionListener(e -> {
				boolean shift = (e.getModifiers() & ActionEvent.SHIFT_MASK) != 0;
				// The anchor is held by id: a feed refresh can redraw the list in another order mid-pick (gone: -1, one row).
				FarmRows.tickRange(ids, shift && pickAnchor != null ? ids.indexOf(pickAnchor) : -1, index, box.isSelected(), picked);
				pickAnchor = ids.get(index);
				sync.run();
			});
			boxes.add(box);
			list.add(box);
		}
	}

	/**
	 * One kind of patch (Herbs, say): its patches as cards, ready first, then in the order Nib Tracker's farm run planner
	 * visits them (each card says where and the teleport). ▣ on the header puts the kind on the game screen.
	 */
	private void kindView(Extras x, String label)
	{
		List<PatchView> ps = new ArrayList<>();
		for (PatchView p : x.patches)
		{
			if (label.equals(p.kindLabel))
			{
				ps.add(p);
			}
		}
		ps.sort(Comparator.comparingInt((PatchView p) -> p.order > 0 ? p.order : Integer.MAX_VALUE).thenComparing(p -> p.region));
		// The pin is the kind's key; an old "farming:Herbs" pin still shows as pinned, and is what a click takes off.
		String legacy = GoalTracker.FARMING + ":" + label;
		String kind = ps.isEmpty() ? "" : ps.get(0).kind;
		boolean hasLegacy = x.pins.contains(legacy);
		String pin = hasLegacy || kind.isEmpty() ? legacy : Favourites.kindPin(kind);
		boolean pinned = hasLegacy || !kind.isEmpty() && x.pins.contains(Favourites.kindPin(kind));
		String key = "farm:kind:" + label;
		list.add(sectionHeader(key, label, String.valueOf(ps.size()), null, pin, pinned));
		if (collapsed.contains(key))
		{
			return;
		}
		for (PatchView p : FarmRows.readyFirst(ps, v -> v.ready))
		{
			list.add(card(patchCard(x, p)));
		}
		if (ps.isEmpty())
		{
			list.add(note("No patches of this kind."));
		}
	}

	/** The icon for a teleport: its item (a cape, a tablet...), or one for its kind (fairy ring, spell, spirit tree, house). */
	private void teleIcon(String cat, String travelItem, JLabel label)
	{
		BufferedImage fixed = null;
		int item = -1;
		switch (cat)
		{
			case "FAIRY_RING":
				item = ItemID.DRAMEN_STAFF;
				break;
			case "SPIRIT_TREE":
				item = ItemID.SPIRIT_TREE_SEED;
				break;
			case "SPELLBOOK":
				fixed = skillIcons.getSkillImage(Skill.MAGIC, true);
				break;
			case "PORTAL_NEXUS":
			case "HOUSE":
				fixed = skillIcons.getSkillImage(Skill.CONSTRUCTION, true);
				break;
			default:
				if (!travelItem.isEmpty() && itemManager != null)
				{
					for (ItemPrice ip : itemManager.search(travelItem))
					{
						if (ip.getName().equalsIgnoreCase(travelItem))
						{
							item = ip.getId();
							break;
						}
					}
				}
				if (item <= 0)
				{
					fixed = skillIcons.getSkillImage(Skill.MAGIC, true);
				}
		}
		if (fixed != null)
		{
			label.setIcon(new ImageIcon(fitTo(fixed, 20)));
		}
		else if (item > 0 && itemManager != null)
		{
			itemIcon(item, 24, label::setIcon);
		}
	}

	private static JMenuItem item(String text, Runnable run)
	{
		JMenuItem i = new JMenuItem(text);
		i.setFont(Look.BODY);
		i.addActionListener(e -> run.run());
		return i;
	}

	/** A quiet line of text in the list, wrapped to the panel so a long one is never cut short. */
	static JComponent note(String text)
	{
		Wrap w = new Wrap(text, Look.SMALL, Look.MUTED, ROOM - 4, 0);
		w.setBorder(new EmptyBorder(2, 2, 2, 2));
		return w;
	}

	/** A plain row (a farm region): its crop's icon, a title, a status on the right in its state's colour. */
	private Card simpleCard(int itemId, String title, String value, Color valueColour)
	{
		Card c = new Card();
		c.icon = cropIcon(itemId);
		c.title = title;
		c.value = value;
		c.valueColour = valueColour;
		return c;
	}

	private boolean picksSection(String name, GoalLayout.Picks picks)
	{
		if (picks.isEmpty())
		{
			return false;
		}
		// ▣ puts that tab's favourites on the game screen (not for Completed).
		String pin = COMPLETED.equals(name) ? null : Favourites.groupPin(name);
		list.add(sectionHeader(name, name, String.valueOf(picks.size()), null, pin, pin != null && lastExtras.pins.contains(pin)));
		if (!collapsed.contains(name))
		{
			picks.groups.forEach(this::group);
			picks.rows.forEach(r -> list.add(card(goalCard(r, r.progress, r.detail))));
		}
		return true;
	}

	/** A main goal and, when opened from the "Show parts" line inside its row, its parts under it (Base 80 and its skills). */
	private void group(GoalLayout.Group g)
	{
		Card main = mainCard(g);
		boolean open = expanded.contains(g.main.id);
		if (!g.parts.isEmpty())
		{
			main.parts = (open ? "Hide parts" : "Show parts") + "  ·  " + g.partsDone() + " of " + g.partsTotal() + " done";
			main.partsToggle = () -> {
				if (!expanded.remove(g.main.id))
				{
					expanded.add(g.main.id);
				}
				redraw();
			};
		}
		list.add(card(main));
		List<Card> under = new ArrayList<>();
		for (Row x : g.extras)
		{
			under.add(goalCard(x, x.progress, x.detail));
		}
		if (open)
		{
			for (Row p : g.parts)
			{
				under.add(goalCard(p, p.progress, p.detail));
			}
		}
		if (!under.isEmpty())
		{
			list.add(children(under));
		}
	}

	/** Rows that hang off the one above, flat and smaller, set in under it. */
	private JComponent children(List<Card> cards)
	{
		JPanel p = new JPanel(new DynamicGridLayout(0, 1, 0, 2));
		p.setOpaque(false);
		p.setBorder(new EmptyBorder(0, CHILD_INDENT, 4, 0));
		for (Card c : cards)
		{
			p.add(row(c, true));
		}
		return p;
	}

	/** A main goal's row, measured by its parts when it has them ("3 / 5" for a yes/no goal with parts). */
	private Card mainCard(GoalLayout.Group g)
	{
		int partsDone = g.partsDone(), partsTotal = g.partsTotal();
		String detail = g.main.progress < 0 && partsTotal > 0 && !g.main.done ? partsDone + " / " + partsTotal : g.main.detail;
		return goalCard(g.main, g.progress(), detail);
	}

	private JComponent sectionHeader(String name, int count)
	{
		return sectionHeader(name, name, String.valueOf(count), null, null, false);
	}

	/**
	 * A section's heading, folded by key: a fold mark, its name and its count. On the right, an "edit" link when there's a
	 * picker, and ▣ when the whole section can go on screen.
	 */
	private JComponent sectionHeader(String key, String name, String count, Runnable edit, String pinId, boolean pinned)
	{
		boolean shut = collapsed.contains(key);
		JPanel p = new JPanel(new BorderLayout(3, 0));
		p.setOpaque(false);
		p.setBorder(new EmptyBorder(6, 0, 2, 2));
		JLabel l = new JLabel(name + "  ·  " + count, new MarkIcon(shut ? Look.Mark.NEXT : Look.Mark.OPEN, Look.MUTED), SwingConstants.LEADING);
		l.setFont(Look.SMALL);
		l.setForeground(COMPLETED.equals(name) ? Look.GOOD : Look.MUTED);
		l.setIconTextGap(4);
		l.setMinimumSize(new Dimension(0, 0));
		p.add(l, BorderLayout.CENTER);
		if (edit != null || pinId != null)
		{
			// "edit" and ▣ take their own clicks, so they don't fold the section.
			JPanel east = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
			east.setOpaque(false);
			if (edit != null)
			{
				JLabel e = link("Edit", edit);
				e.setToolTipText("Tick several at once");
				east.add(e);
			}
			if (pinId != null)
			{
				east.add(glyph(false, pinned, "Show on game screen", "Remove from game screen", () -> onPin.accept(pinId)));
			}
			p.add(east, BorderLayout.EAST);
		}
		p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		p.setToolTipText(shut ? "Show " + name.toLowerCase() : "Hide " + name.toLowerCase());
		Press.onClick(p, () -> {
			if (justDragged)
			{
				justDragged = false;
				return;
			}
			if (!collapsed.remove(key))
			{
				collapsed.add(key);
			}
			redraw();
		});
		return p;
	}

	/** The open goals, the latest to move first, with the Slayer task among them. */
	List<GoalLayout.Group> workingOn(GoalLayout.Layout layout, Extras x)
	{
		Map<String, GoalLayout.Group> byId = new HashMap<>();
		layout.sections.values().forEach(gs -> gs.forEach(g -> byId.put(g.main.id, g)));
		Row task = slayerTask();
		if (task != null)
		{
			byId.put(task.id, new GoalLayout.Group(task, Collections.emptyList()));
		}
		List<GoalLayout.Group> out = new ArrayList<>();
		for (String id : x.latest)
		{
			GoalLayout.Group g = byId.get(id);
			if (g != null)
			{
				out.add(g);
			}
		}
		return out;
	}

	/** A goal on the first page: its row without ★ and ▣, which are on its own page and in its right-click menu. */
	JComponent homeGoal(GoalLayout.Group g)
	{
		Card c = mainCard(g);
		c.favTab = null;
		c.pinId = null;
		return card(c);
	}

	/** One goal as a row. progress and detail can differ from the row's own (a main goal measured by its parts). */
	private Card goalCard(Row r, double progress, String detail)
	{
		Card c = new Card();
		c.id = r.id;
		// Its ★ saves under the goal's own tab, also when clicked in Overview.
		c.favTab = r.category;
		c.pinId = r.id;
		c.fav = favourites(r.category).contains(r.id);
		c.pinned = r.pinned;
		c.icon = l -> icon(r, l);
		c.title = r.title;
		c.titleColour = r.done ? Look.MUTED : Look.FG;
		c.value = r.done ? "Done" : detail.replace(" / ", "/");
		c.check = r.done;
		c.valueColour = r.done ? Look.GOOD : Look.FG_2;
		// Quests are done or not: their state is the value, with no bar or percentage.
		boolean measured = progress >= 0 && !("Quests".equals(r.category) && r.partsTotal == 0);
		c.progress = r.done ? 1 : measured ? progress : -1;
		c.barDone = r.done;
		// What's left; the bar says how far along it is.
		c.sub = r.done ? (r.points > 0 ? "+" + r.points + " points" : "") : r.hint.isEmpty() && measured ? Math.round(progress * 100) + "%" : r.hint;
		c.tooltip = "<html>" + escape(r.title) + (measured && !r.done ? "<br>" + Math.round(progress * 100) + "% there" : "") + (r.info.isEmpty() ? "" : "<br>" + escape(r.info)) + (r.link == null ? "" : r.link.startsWith(GoalTracker.WIKI) ? "<br>Click for the OSRS Wiki" : "<br>Click to open it in Nib Tracker")
			+ "<br>Right-click to " + (r.pinned ? "remove it from" : "show it on") + " the game screen</html>";
		// Right-click: show this goal on the game screen, or take it off.
		JPopupMenu menu = new JPopupMenu();
		menu.add(item(r.pinned ? "Remove from game screen" : "Show on game screen", () -> onPin.accept(r.id)));
		c.menu = menu;
		if (r.link != null)
		{
			c.click = () -> LinkBrowser.browse(r.link);
		}
		return c;
	}

	JComponent card(Card c)
	{
		return row(c, false);
	}

	/**
	 * One row, drawn the same on every page: the icon (its slot kept when there's none, so rows line up), the title wrapping
	 * beside the value, the quieter line with ★ and ▣ on its right, the bar when there's progress, and a main goal's "Show
	 * parts" line. A top-level row sits on a rounded tile that lifts under the mouse; a child (a main goal's part) is flat and
	 * smaller. ★ and ▣ show when they're on and otherwise only while the row is under the mouse or focused; among the
	 * favourites every row is one, so its ★ waits too.
	 * Rows take keyboard focus: Enter opens, Shift+F10 or the menu key opens the right-click menu.
	 */
	private JComponent row(Card c, boolean child)
	{
		Surface p = new Surface(child || c.bare);
		p.setLayout(new BorderLayout(9, 0));
		p.setBorder(child ? new EmptyBorder(4, 0, 4, 10) : new EmptyBorder(8, 10, 8, 10));

		int iconSize = child ? CHILD_ICON : c.iconSize;
		JLabel icon = new IconSlot(iconSize);
		icon.setPreferredSize(new Dimension(iconSize, iconSize));
		icon.setHorizontalAlignment(SwingConstants.CENTER);
		icon.setVerticalAlignment(SwingConstants.TOP);
		if (c.icon != null)
		{
			c.icon.accept(icon);
		}
		p.add(icon, BorderLayout.WEST);

		JPanel body = new JPanel(new DynamicGridLayout(0, 1, 0, 2));
		body.setOpaque(false);

		boolean impliedFav = c.fav && GOALS.equals(view) && STARRED.equals(filter.get(GOALS));
		JLabel star = glyph(true, c.fav, "Add to favourites", "Remove from favourites",
			c.favTab == null ? null : () -> onFavourite.accept(c.favTab, c.id));
		JLabel pin = glyph(false, c.pinned, "Show on game screen", "Remove from game screen",
			c.pinId == null ? null : () -> onPin.accept(c.pinId));
		Runnable hideGlyphs = () -> {
			reveal(star, c.fav && !impliedFav);
			reveal(pin, c.pinned);
		};
		Runnable showGlyphs = () -> {
			reveal(star, true);
			reveal(pin, true);
		};
		hideGlyphs.run();
		JPanel glyphs = new JPanel(new GridLayout(1, 2, 2, 0));
		glyphs.setOpaque(false);
		glyphs.add(pin);
		glyphs.add(star);
		boolean hasGlyphs = c.favTab != null || c.pinId != null;

		JLabel value = new JLabel(c.value);
		value.setFont(Look.VALUE);
		value.setForeground(c.valueColour);
		if (c.check && !c.value.isEmpty())
		{
			value.setIcon(new MarkIcon(Look.Mark.DONE, c.valueColour));
			value.setIconTextGap(2);
		}
		int text = child ? CHILD_TEXT : TEXT + ICON - iconSize - (c.chevron != null ? 21 : 0), valueWidth = value.getPreferredSize().width;
		// A long value (a timer's "Resets in 14h 3m"), or a yes/no goal's "In progress" with nothing under it, goes on the
		// next line, so the title has the row's whole width.
		boolean below = !c.value.isEmpty() && (valueWidth > WIDE_VALUE || c.sub.isEmpty() && c.progress < 0 && hasGlyphs);
		JPanel line = new JPanel(new BorderLayout(6, 0));
		line.setOpaque(false);
		line.add(new Wrap(c.title, child ? Look.VALUE : Look.TITLE, child ? Look.FG_2 : c.titleColour,
			text - (below || c.value.isEmpty() ? 0 : valueWidth + 6), 3), BorderLayout.CENTER);
		if (!below && !c.value.isEmpty())
		{
			value.setVerticalAlignment(SwingConstants.TOP);
			value.setBorder(new EmptyBorder(1, 0, 0, 0));
			line.add(value, BorderLayout.EAST);
		}
		body.add(line);
		if (below)
		{
			body.add(withGlyphs(value, c.sub.isEmpty() && hasGlyphs ? glyphs : null));
		}
		if (!c.sub.isEmpty())
		{
			// Wraps to the row's width, so a task description is shown in full.
			body.add(withGlyphs(new Wrap(c.sub, Look.SMALL, c.subColour, text - (hasGlyphs ? GLYPHS + 6 : 0), 0), hasGlyphs ? glyphs : null));
		}
		else if (hasGlyphs && !below)
		{
			body.add(withGlyphs(new JLabel(), glyphs));
		}
		if (c.progress >= 0)
		{
			Bar bar = new Bar(child ? 2 : 3);
			bar.set(c.progress, c.barDone);
			bar.fixed = c.barColour;
			body.add(bar);
		}

		JLabel parts = null;
		if (c.parts != null)
		{
			parts = link(c.parts, c.partsToggle);
			body.add(parts);
		}
		// Kept at its own height and, on a one-line row, level with the icon's middle: the layout above would stretch it.
		JPanel held = new JPanel(new BorderLayout());
		held.setOpaque(false);
		held.setBorder(new EmptyBorder(Math.max(0, (iconSize - body.getPreferredSize().height) / 2), 0, 0, 0));
		held.add(body, BorderLayout.NORTH);
		p.add(held, BorderLayout.CENTER);
		if (c.chevron != null)
		{
			p.add(new JLabel(new MarkIcon(c.chevron, Look.MUTED)), BorderLayout.EAST);
		}

		p.setToolTipText(c.tooltip);
		if (c.menu != null)
		{
			p.setComponentPopupMenu(c.menu);
			inheritMenu(p);
		}
		if (c.click != null)
		{
			p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			Press.onClick(p, c.click);
		}
		// Moving onto ★, ▣ or "Show parts" (they take their own clicks) keeps the row lit; it goes out only on leaving the row.
		MouseAdapter hover = new MouseAdapter()
		{
			@Override
			public void mouseEntered(MouseEvent e)
			{
				p.hover(true);
				showGlyphs.run();
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				Point at = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), p);
				if (!p.contains(at))
				{
					p.hover(false);
					if (!p.isFocusOwner())
					{
						hideGlyphs.run();
					}
				}
			}
		};
		p.addMouseListener(hover);
		star.addMouseListener(hover);
		pin.addMouseListener(hover);
		if (parts != null)
		{
			parts.addMouseListener(hover);
		}
		keys(p, c, showGlyphs, hideGlyphs);
		return p;
	}

	private static JComponent withGlyphs(JComponent what, JComponent glyphs)
	{
		JPanel p = new JPanel(new BorderLayout(6, 0));
		p.setOpaque(false);
		p.add(what, BorderLayout.CENTER);
		if (glyphs != null)
		{
			p.add(glyphs, BorderLayout.EAST);
		}
		return p;
	}

	/** Keyboard for a row: it takes focus (a ring shows it), Enter opens it, Shift+F10 or the menu key opens its menu. */
	private static void keys(Surface p, Card c, Runnable showGlyphs, Runnable hideGlyphs)
	{
		p.setFocusable(true);
		p.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusGained(FocusEvent e)
			{
				p.focus(true);
				showGlyphs.run();
			}

			@Override
			public void focusLost(FocusEvent e)
			{
				p.focus(false);
				if (!p.isHovered())
				{
					hideGlyphs.run();
				}
			}
		});
		if (c.click != null)
		{
			p.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
			p.getActionMap().put("open", action(c.click));
		}
		if (c.menu != null)
		{
			p.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_F10, InputEvent.SHIFT_DOWN_MASK), "menu");
			p.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_CONTEXT_MENU, 0), "menu");
			p.getActionMap().put("menu", action(() -> c.menu.show(p, 12, p.getHeight())));
		}
	}

	private static AbstractAction action(Runnable run)
	{
		return new AbstractAction()
		{
			@Override
			public void actionPerformed(ActionEvent e)
			{
				run.run();
			}
		};
	}

	/** Shows ★ or ▣ (its icon is kept on the label) or leaves its space empty, so values stay lined up either way. */
	private static void reveal(JLabel glyph, boolean show)
	{
		Object icon = glyph.getClientProperty(Glyph.class);
		if (icon instanceof Glyph)
		{
			glyph.setIcon(show ? (Glyph) icon : null);
		}
	}

	/**
	 * ★ or ▣ at 14px, with its own tooltip. A click on it is its own (the row's click, its wiki link, doesn't fire) and
	 * flips it at once; the redraw after the setting is saved agrees. With nothing to toggle, an empty space of the same
	 * size, so values still line up.
	 */
	private static JLabel glyph(boolean star, boolean on, String addTip, String removeTip, Runnable toggle)
	{
		JLabel g = new JLabel();
		g.setPreferredSize(new Dimension(14, 14));
		g.setHorizontalAlignment(SwingConstants.CENTER);
		g.setVerticalAlignment(SwingConstants.TOP);
		if (toggle == null)
		{
			return g;
		}
		Glyph icon = new Glyph(star, on);
		g.setIcon(icon);
		g.putClientProperty(Glyph.class, icon);
		g.setToolTipText(on ? removeTip : addTip);
		g.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		g.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				e.consume();
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				e.consume();
				if (SwingUtilities.isLeftMouseButton(e) && g.contains(e.getPoint()))
				{
					icon.on = !icon.on;
					g.setToolTipText(icon.on ? removeTip : addTip);
					g.repaint();
					SwingUtilities.invokeLater(toggle);
				}
			}
		});
		return g;
	}

	/** Skill icon, the item's own picture if it's a tradeable item, or a picture for the kind of goal. */
	private void icon(Row r, JLabel label)
	{
		if ("Combat achievements".equals(r.category))
		{
			label.setIcon(icons.computeIfAbsent("ca", k -> new ImageIcon(fitTo(CA_BOOK, ICON))));
			return;
		}
		if (r.skill != null)
		{
			label.setIcon(skillIcon(r.skill, ICON));
			return;
		}
		int id = r.fallbackItem;
		if (r.itemId > 0)
		{
			id = r.itemId;
		}
		else if (r.item != null)
		{
			for (ItemPrice p : itemManager.search(r.item))
			{
				if (p.getName().equalsIgnoreCase(r.item))
				{
					id = p.getId();
					break;
				}
			}
		}
		if (id > 0)
		{
			itemIcon(id, ICON, label::setIcon);
		}
	}

	/** Sets what happens when a goal is put on or taken off the game screen. */
	void onPin(Consumer<String> onPin)
	{
		this.onPin = onPin;
	}

	/** Sets what happens when a row's ★ is clicked: called with the row's home tab and its id. */
	void onFavourite(BiConsumer<String, String> onFavourite)
	{
		this.onFavourite = onFavourite;
	}

	void onDailyDone(Consumer<String> onDailyDone)
	{
		this.onDailyDone = onDailyDone;
	}

	void onRegion(Consumer<String> onRegion)
	{
		this.onRegion = onRegion;
	}

	/** Sets what the All patches picker's Done does: called with every hidden region. */
	void onRegionsSet(Consumer<Set<String>> onRegionsSet)
	{
		this.onRegionsSet = onRegionsSet;
	}

	/** Sets what hides Overview's reordering tip for good. */
	void onHideTip(Runnable onHideTip)
	{
		this.onHideTip = onHideTip;
	}

	/** Overview's tip on reordering its sections, with Hide to put it away once it's been read. */
	private JComponent reorderTip()
	{
		JLabel hide = link("Hide", () -> {
			lastExtras.overviewTipHidden = true;
			onHideTip.run();
			redraw();
		});
		hide.setVerticalAlignment(SwingConstants.TOP);
		hide.setToolTipText("Hide this tip");
		JPanel p = new JPanel(new BorderLayout(8, 0));
		p.setOpaque(false);
		p.setBorder(new EmptyBorder(0, 2, 0, 2));
		p.add(new Wrap("Drag a heading, or right-click it, to change the order of these sections.", Look.SMALL, Look.MUTED,
			ROOM - 4 - 8 - hide.getPreferredSize().width, 0), BorderLayout.CENTER);
		p.add(hide, BorderLayout.EAST);
		return p;
	}

	/** Sets what saves Overview's section order: called with every section, top to bottom. */
	void onOverviewOrder(Consumer<List<String>> onOverviewOrder)
	{
		this.onOverviewOrder = onOverviewOrder;
	}

	/**
	 * Lets an Overview heading be dragged onto another to move its section there (the target shows a gold line where it
	 * will land), and adds Move up, Move down and Reset order to its right-click menu for doing the same without a drag.
	 */
	private void draggable(JComponent header, String section, List<String> order)
	{
		overviewHeaders.put(section, header);
		header.setToolTipText("Click to fold, drag to move");
		MouseAdapter drag = new MouseAdapter()
		{
			private Point start;
			private boolean moving;

			@Override
			public void mousePressed(MouseEvent e)
			{
				start = SwingUtilities.isLeftMouseButton(e) ? e.getPoint() : null;
				moving = false;
			}

			@Override
			public void mouseDragged(MouseEvent e)
			{
				if (start == null || !moving && start.distance(e.getPoint()) < 5)
				{
					return;
				}
				moving = true;
				header.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
				String onto = dropTarget(header, e);
				markDrop(onto == null || onto.equals(section) ? null : overviewHeaders.get(onto), order.indexOf(onto) > order.indexOf(section));
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (!moving)
				{
					return;
				}
				moving = false;
				// Only a release over the heading would also fold it; one anywhere else has no click to swallow.
				justDragged = header.contains(e.getPoint());
				header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
				markDrop(null, false);
				String onto = dropTarget(header, e);
				if (onto != null && !onto.equals(section))
				{
					setOverviewOrder(GoalLayout.move(order, section, onto));
				}
			}
		};
		header.addMouseListener(drag);
		header.addMouseMotionListener(drag);

		JPopupMenu menu = header.getComponentPopupMenu() != null ? header.getComponentPopupMenu() : new JPopupMenu();
		if (menu.getComponentCount() > 0)
		{
			menu.addSeparator();
		}
		int at = order.indexOf(section);
		List<String> shown = new ArrayList<>(overviewHeaders.keySet());
		if (shown.indexOf(section) > 0)
		{
			String above = shown.get(shown.indexOf(section) - 1);
			menu.add(item("Move up", () -> setOverviewOrder(GoalLayout.move(order, section, above))));
		}
		menu.add(item("Move down", () -> {
			// The next shown section below, if any; sections with nothing starred are skipped over.
			List<String> rest = order.subList(at + 1, order.size());
			rest.stream().filter(overviewHeaders::containsKey).findFirst()
				.ifPresent(below -> setOverviewOrder(GoalLayout.move(order, section, below)));
		}));
		menu.add(item("Reset order", () -> setOverviewOrder(GoalLayout.overviewOrder(""))));
		header.setComponentPopupMenu(menu);
		inheritMenu(header);
	}

	/** The section whose heading or rows are under the pointer: the last heading at or above it (the first, above them all). */
	private String dropTarget(JComponent header, MouseEvent e)
	{
		int y = SwingUtilities.convertPoint(header, e.getPoint(), list).y;
		String onto = null;
		for (Map.Entry<String, JComponent> h : overviewHeaders.entrySet())
		{
			if (onto == null || h.getValue().getY() <= y)
			{
				onto = h.getKey();
			}
		}
		return onto;
	}

	/** Marks the heading a drag will land on with a gold line, above it when moving up and below it when moving down. */
	private void markDrop(JComponent target, boolean below)
	{
		if (dropMark != null)
		{
			dropMark.setBorder(dropMarkBorder);
		}
		dropMark = target;
		if (target != null)
		{
			dropMarkBorder = target.getBorder();
			target.setBorder(BorderFactory.createCompoundBorder(
				BorderFactory.createMatteBorder(below ? 0 : 2, 0, below ? 2 : 0, 0, Look.ACCENT), dropMarkBorder));
		}
	}

	/** Saves Overview's new order and shows it at once (the saved setting comes back the same). */
	private void setOverviewOrder(List<String> order)
	{
		lastExtras.overviewOrder.clear();
		lastExtras.overviewOrder.addAll(order);
		onOverviewOrder.accept(order);
		SwingUtilities.invokeLater(this::redraw);
	}

	void onFavouritesSet(BiConsumer<String, List<String>> onFavouritesSet)
	{
		this.onFavouritesSet = onFavouritesSet;
	}

	/* The right-click menu works anywhere on the row, labels included. */
	private static void inheritMenu(Container c)
	{
		for (Component k : c.getComponents())
		{
			if (k instanceof JComponent)
			{
				((JComponent) k).setInheritsPopupMenu(true);
			}
			if (k instanceof Container)
			{
				inheritMenu((Container) k);
			}
		}
	}

	/**
	 * Runs once an item image has loaded, on the Swing thread. An image already loaded runs it straight away, so a redraw
	 * shows its icons at once; one still loading finishes on the client thread, and is handed to the Swing thread from
	 * there (setting an icon from the client thread can leave half-drawn rows behind).
	 */
	private static void onLoaded(AsyncBufferedImage img, Runnable r)
	{
		img.onLoaded(() -> {
			if (SwingUtilities.isEventDispatchThread())
			{
				r.run();
			}
			else
			{
				SwingUtilities.invokeLater(r);
			}
		});
	}

	/**
	 * An item's icon at this size, from the cache when it's been drawn before. Until it loads, a blank icon of the same
	 * size holds its place, so text beside it doesn't jump when it arrives.
	 */
	void itemIcon(int item, int size, Consumer<Icon> set)
	{
		String key = "item:" + item + ":" + size;
		Icon cached = icons.get(key);
		if (cached != null)
		{
			set.accept(cached);
			return;
		}
		set.accept(new ImageIcon(new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)));
		AsyncBufferedImage img = itemManager.getImage(item);
		onLoaded(img, () -> {
			Icon i = new ImageIcon(fitTo(img, size));
			icons.put(key, i);
			set.accept(i);
		});
	}

	/** An image scaled to fit a square of this size, keeping its shape. */
	private static BufferedImage fitTo(BufferedImage img, int size)
	{
		if (img == null)
		{
			return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		}
		double s = Math.min((double) size / img.getWidth(), (double) size / img.getHeight());
		return ImageUtil.resizeImage(img, Math.max(1, (int) Math.round(img.getWidth() * s)), Math.max(1, (int) Math.round(img.getHeight() * s)));
	}

	static String tip(String title, String text)
	{
		return "<html>" + escape(title) + "<br><div style='width:180px'>" + escape(text) + "</div></html>";
	}

	private static String escape(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}

	/**
	 * A row's background: a rounded tile, lifted and outlined under the mouse, with a ring in the accent when it has keyboard
	 * focus. A flat one (a child row, or one on a card) has no tile.
	 */
	private static final class Surface extends JPanel
	{
		private final boolean flat;
		private boolean hovered;
		private boolean focused;

		Surface(boolean flat)
		{
			this.flat = flat;
			setOpaque(false);
		}

		void hover(boolean on)
		{
			hovered = on;
			repaint();
		}

		boolean isHovered()
		{
			return hovered;
		}

		void focus(boolean on)
		{
			focused = on;
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			Look.smooth(g2);
			if (!flat)
			{
				Look.box(g2, 0, 0, getWidth(), getHeight(), Look.RADIUS, hovered ? Look.TILE_HI : Look.TILE, hovered ? Look.LINE : null);
			}
			if (focused)
			{
				Look.box(g2, 0, 0, getWidth(), getHeight(), Look.RADIUS, null, Look.ACCENT);
			}
			g2.dispose();
		}
	}

	/**
	 * Text wrapped to the width it's given, measured with the font it's drawn in (Swing's html labels measured our font
	 * differently from how they drew it, and cut words off at the edge). It starts from a width worked out ahead, and
	 * wraps again to the width the panel really gives it, which is what keeps rows inside the panel whatever its width
	 * in the client. Past maxLines (0: no limit) the last line ends with "…", the row's tooltip having it all.
	 */
	private static final class Wrap extends JComponent
	{
		private static final Dimension NARROW = new Dimension(1, 1);
		private final String text;
		private final Font font;
		private final int maxLines;
		private final int lineHeight;
		private final float ascent;
		private List<String> lines;
		private int width;

		Wrap(String text, Font font, Color colour, int width, int maxLines)
		{
			this.text = text;
			this.font = font;
			this.maxLines = maxLines;
			this.width = Math.max(1, width);
			setForeground(colour);
			lineHeight = Math.round(font.getSize2D() * 1.28f);
			LineMetrics m = font.getLineMetrics("Ag", Look.FRC);
			ascent = m.getAscent() + (lineHeight - m.getAscent() - m.getDescent()) / 2;
			lines = Look.wrap(font, text, this.width, maxLines);
		}

		/** Given its real width: wraps again to it, and has the panel laid out again if that changed its height. */
		@Override
		public void setBounds(int x, int y, int w, int h)
		{
			super.setBounds(x, y, w, h);
			Insets in = getInsets();
			int room = w - in.left - in.right;
			if (room > 0 && room != width)
			{
				width = room;
				int before = lines.size();
				lines = Look.wrap(font, text, width, maxLines);
				if (lines.size() != before)
				{
					SwingUtilities.invokeLater(this::revalidate);
				}
			}
		}

		/** As tall as its lines; it asks for no width, so it never pushes a row wider than the panel. */
		@Override
		public Dimension getPreferredSize()
		{
			Insets in = getInsets();
			return new Dimension(1, lines.size() * lineHeight + in.top + in.bottom);
		}

		@Override
		public Dimension getMinimumSize()
		{
			return NARROW;
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			Look.smooth(g2);
			Insets in = getInsets();
			for (int i = 0; i < lines.size(); i++)
			{
				Look.text(g2, font, getForeground(), lines.get(i), in.left, in.top + i * lineHeight + ascent);
			}
			g2.dispose();
		}
	}

	/** One of the drawn marks as an icon: a ✓ before a value, a section's fold sign, a row's ›. */
	private static final class MarkIcon implements Icon
	{
		private final Look.Mark mark;
		private final Color colour;

		MarkIcon(Look.Mark mark, Color colour)
		{
			this.mark = mark;
			this.colour = colour;
		}

		@Override
		public int getIconWidth()
		{
			return 12;
		}

		@Override
		public int getIconHeight()
		{
			return 12;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			Look.smooth(g2);
			Look.mark(g2, mark, x, y, colour);
			g2.dispose();
		}
	}

	/**
	 * The Bingo tab's picture: a small chequerboard, gold and cream squares, drawn here (there's no board item in the
	 * game, and the Games Room logo is a website picture, not one the client has). An image, so the tab can dim it.
	 */
	static BufferedImage chequerboard(int size)
	{
		int n = 4, cell = (size - 2) / n, side = cell * n, at = (size - side) / 2;
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(Look.WELL);
		g.fillRoundRect(at - 1, at - 1, side + 2, side + 2, 4, 4);
		for (int r = 0; r < n; r++)
		{
			for (int c = 0; c < n; c++)
			{
				g.setColor((r + c) % 2 == 0 ? BOARD_GOLD : BOARD_CREAM);
				g.fillRect(at + c * cell, at + r * cell, cell, cell);
			}
		}
		g.setColor(BOARD_EDGE);
		g.drawRoundRect(at - 1, at - 1, side + 1, side + 1, 4, 4);
		g.dispose();
		return img;
	}

	/** An icon slot that scales what it's given down to its size (a child row's 18px from the usual 28px icons). */
	private static final class IconSlot extends JLabel
	{
		private final int size;

		IconSlot(int size)
		{
			this.size = size;
		}

		@Override
		public void setIcon(Icon icon)
		{
			if (icon instanceof ImageIcon && (icon.getIconWidth() > size || icon.getIconHeight() > size))
			{
				icon = new ImageIcon(fitTo(ImageUtil.bufferedImageFromImage(((ImageIcon) icon).getImage()), size));
			}
			super.setIcon(icon);
		}
	}

	/** A slim rounded progress bar, green when done. */
	private static final class Bar extends JComponent
	{
		private final int thickness;
		private double value;
		private boolean done;
		/* A set colour for the fill (amber for a diseased spirit tree), or null for the usual. */
		Color fixed;

		Bar(int thickness)
		{
			this.thickness = thickness;
			// Room round it, so it stands clear of the line above.
			setPreferredSize(new Dimension(0, thickness + 4));
		}

		void set(double value, boolean done)
		{
			this.value = Math.max(0, Math.min(1, value));
			this.done = done;
			repaint();
		}

		@Override
		protected void paintComponent(Graphics g)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			Look.smooth(g2);
			Look.bar(g2, 0, (getHeight() - thickness) / 2.0, getWidth(), thickness, value, fixed != null ? fixed : done ? Look.GOOD : null);
			g2.dispose();
		}
	}

	/** ★ or ▣ at 14px: orange when on, grey when off. Drawn rather than typed, as the RuneScape fonts have neither. */
	private static final class Glyph implements Icon
	{
		private final boolean star;
		boolean on;

		Glyph(boolean star, boolean on)
		{
			this.star = star;
			this.on = on;
		}

		@Override
		public int getIconWidth()
		{
			return 14;
		}

		@Override
		public int getIconHeight()
		{
			return 14;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setColor(on ? Look.ACCENT : Look.MUTED);
			if (star)
			{
				g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				Path2D.Double s = new Path2D.Double();
				for (int i = 0; i < 10; i++)
				{
					double r = i % 2 == 0 ? 6.5 : 2.7;
					double a = -Math.PI / 2 + i * Math.PI / 5;
					double px = x + 7 + r * Math.cos(a), py = y + 7.5 + r * Math.sin(a);
					if (i == 0)
					{
						s.moveTo(px, py);
					}
					else
					{
						s.lineTo(px, py);
					}
				}
				s.closePath();
				g2.fill(s);
			}
			else
			{
				// A square in a square, kept crisp (no smoothing) at this size.
				g2.drawRect(x + 1, y + 1, 11, 11);
				g2.fillRect(x + 4, y + 4, 6, 6);
			}
			g2.dispose();
		}
	}

	static int fallbackItem(String category)
	{
		switch (category)
		{
			case "Quests":
				return ItemID.SKILLCAPE_QP;
			case "Collection log":
				return ItemID.COLLECTION_LOG;
			case "Items":
				return ItemID.COINS;
			case "Achievement diaries":
				return ItemID.SKILLCAPE_AD_TRIMMED;
			case "Skills":
				return ItemID.SKILLCAPE_MAX;
			default:
				return -1;
		}
	}
}
