package com.nibtracker;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.border.EmptyBorder;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.ui.DynamicGridLayout;
import net.runelite.client.util.LinkBrowser;

/**
 * The panel's first page: four numbers that open their pages, one bright card for what to do next (a route or a farm run you're
 * on, else patches that are ready, else daily tasks), your patches run by run (the runs you choose, each opening where it is),
 * and the goals you last got further with.
 * Swing thread only.
 */
final class HomePage
{
	private static final int RUNS = 5, GOALS = 3;
	private static final int PICTURE = 38;
	/* The picker of which farm runs show here. */
	private static final String RUNS_SHOWN = "Farm runs shown";
	static final String FARM_PAGE = NibTrackerApi.SITE + "/#farm";

	private final GoalsPanel panel;
	/* What the player has open below the first few runs, and the order things were last shown in (see settle). */
	private boolean allRuns, allItems;
	private String openRun = "";
	private boolean openPath;
	private List<String> runOrder = Collections.emptyList();
	private List<String> goalOrder = Collections.emptyList();

	HomePage(GoalsPanel panel)
	{
		this.panel = panel;
	}

	List<JComponent> parts(GoalLayout.Layout layout, GoalsPanel.Extras x, SiteSends.Shown sent)
	{
		List<JComponent> out = new ArrayList<>();
		out.add(across(patches(x), dailies(x)));
		out.add(across(goals(layout), bingo(x)));
		out.add(gap(2));

		SentPath.View path = sent == null ? null : sent.path;
		boolean route = sent != null && sent.route != null && (path == null || !path.on);
		Set<String> hidden = x.list(Favourites.HIDDEN_RUNS);
		List<PatchGroups.Group> all = x.farmOn ? x.farmRuns : Collections.emptyList();
		List<PatchGroups.Group> runs = settle(all.stream().filter(g -> !hidden.contains(g.key)).collect(Collectors.toList()), g -> g.key, runOrder);
		runOrder = keys(runs, g -> g.key);
		PatchGroups.Group top = !route && path == null && !runs.isEmpty() && runs.get(0).ready > 0 ? runs.get(0) : null;
		long due = due(x);
		if (route)
		{
			out.add(routeCard(sent));
			toBring(out, sent.bag);
			stops(out, sent.stops);
			if (path != null)
			{
				out.add(pathRow(path));
			}
		}
		else if (path != null)
		{
			out.add(pathCard(path));
		}
		else if (top == null && due > 0)
		{
			out.add(dayCard(due));
		}
		if (sent != null)
		{
			sent(out, sent, route);
		}
		if (x.farmOn)
		{
			farmRuns(out, all, runs, top, x);
		}
		workingOn(out, layout, x);
		return out;
	}

	private void farmRuns(List<JComponent> out, List<PatchGroups.Group> all, List<PatchGroups.Group> runs, PatchGroups.Group top, GoalsPanel.Extras x)
	{
		int off = all.size() - runs.size();
		if (panel.picking(RunBuilder.PICK))
		{
			out.addAll(panel.builder.parts(x));
			return;
		}
		if (panel.picking(RUNS_SHOWN))
		{
			out.add(GoalsPanel.head("Farm runs to show here", null, null));
			out.addAll(panel.runPicker(all));
			return;
		}
		JComponent head = GoalsPanel.head(off == 0 ? "Farm runs" : "Farm runs, " + off + " hidden", all.isEmpty() ? null : "Choose",
			() -> panel.openPicker("", RUNS_SHOWN, keys(runs, g -> g.key)));
		head.setToolTipText("Choose which farm runs show here");
		out.add(head);
		if (top != null)
		{
			out.add(runCard(top, x));
		}
		List<PatchGroups.Group> rest = new ArrayList<>(runs);
		rest.remove(top);
		// One more is shown rather than hidden behind a button that takes the same room.
		int shown = allRuns || rest.size() <= RUNS + 1 ? rest.size() : RUNS;
		rest.subList(0, shown).forEach(g -> out.add(g.key.equals(openRun) ? openRow(g, x) : panel.card(runData(g, false, () -> toggle(g)))));
		if (rest.size() > RUNS + 1)
		{
			out.add(Press.button(allRuns ? "Show fewer" : rest.size() - shown + " more runs", null, 26, () -> {
				allRuns = !allRuns;
				panel.redraw();
			}));
		}
		out.add(Press.button("Set up a run", Look.Mark.ADD, 30, () -> panel.builder.open(Collections.emptyList())));
	}

	private void workingOn(List<JComponent> out, GoalLayout.Layout layout, GoalsPanel.Extras x)
	{
		List<GoalLayout.Group> goals = settle(panel.workingOn(layout, x), g -> g.main.id, goalOrder);
		goalOrder = keys(goals, g -> g.main.id);
		out.add(GoalsPanel.head("Working on, latest first", "All goals", () -> panel.open(GoalsPanel.GOALS)));
		if (goals.isEmpty())
		{
			out.add(GoalsPanel.note("No open goals. Add some on the website."));
		}
		goals.stream().limit(GOALS).forEach(g -> out.add(panel.homeGoal(g)));
	}

	/**
	 * While the mouse is over the panel, things stay in the order they were in, so nothing slides away from under it; what's
	 * new goes last. They take their new order once it has left.
	 */
	private <T> List<T> settle(List<T> now, Function<T, String> key, List<String> before)
	{
		List<T> out = new ArrayList<>(now);
		if (panel.underMouse())
		{
			out.sort(Comparator.comparingInt(t -> before.contains(key.apply(t)) ? before.indexOf(key.apply(t)) : before.size()));
		}
		return out;
	}

	private static <T> List<String> keys(List<T> of, Function<T, String> key)
	{
		List<String> out = new ArrayList<>();
		of.forEach(t -> out.add(key.apply(t)));
		return out;
	}

	private static long due(GoalsPanel.Extras x)
	{
		return x.dailiesOn ? x.dailies.stream().filter(d -> d.due).count() : 0;
	}

	/* ---- the four numbers */

	private JComponent patches(GoalsPanel.Extras x)
	{
		int ready = 0, total = 0;
		for (PatchGroups.Group g : x.farmGroups)
		{
			ready += g.ready;
			total += g.total;
		}
		boolean none = !x.farmOn || total == 0;
		return tile(!x.farmOn ? "Off" : total == 0 ? "None" : String.valueOf(ready), none ? "farm timers" : ready == 1 ? "patch ready" : "patches ready",
			none ? Look.MUTED : ready > 0 ? Look.GOOD : Look.FG, none ? -1 : (double) ready / total, set -> set.accept(panel.farmingIcon(23)), GoalsPanel.FARMING);
	}

	private JComponent dailies(GoalsPanel.Extras x)
	{
		long due = due(x);
		int total = x.dailies.size();
		boolean none = !x.dailiesOn || total == 0;
		return tile(!x.dailiesOn ? "Off" : total == 0 ? "None" : String.valueOf(due), none ? "daily tasks" : due == 1 ? "daily task due" : "daily tasks due",
			none ? Look.MUTED : due > 0 ? Look.FLAME : Look.FG, none ? -1 : (double) (total - due) / total,
			set -> panel.itemIcon(ItemID.GIANT_STOPWATCH, 23, set), GoalsPanel.DAILIES);
	}

	private JComponent goals(GoalLayout.Layout layout)
	{
		int done = layout.completed.size(), open = 0;
		double sum = done;
		for (List<GoalLayout.Group> s : layout.sections.values())
		{
			open += s.size();
			sum += s.stream().mapToDouble(g -> Math.max(0, g.progress())).sum();
		}
		int total = open + done;
		return tile(total == 0 ? "None" : Math.round(sum / total * 100) + "%", total == 0 ? "goals" : done + " of " + total + " goals",
			total == 0 ? Look.MUTED : Look.FG, total == 0 ? -1 : sum / total, set -> panel.itemIcon(ItemID.SKILLCAPE_MAX, 23, set), GoalsPanel.GOALS);
	}

	private JComponent bingo(GoalsPanel.Extras x)
	{
		long done = x.boards.isEmpty() ? 0 : x.boards.get(0).done(), total = x.boards.isEmpty() ? 0 : x.boards.get(0).total();
		return tile(total == 0 ? "None" : done + "/" + total, total == 0 ? "bingo board" : "bingo tiles", total == 0 ? Look.MUTED : Look.FG,
			total == 0 ? -1 : (double) done / total, set -> set.accept(new ImageIcon(GoalsPanel.chequerboard(22))), GoalsPanel.BINGO);
	}

	private Press tile(String number, String label, Color colour, double progress, Consumer<Consumer<Icon>> icon, String opens)
	{
		Press p = new Press(66, Look.RADIUS, () -> panel.open(opens))
		{
			@Override
			void draw(Graphics2D g, int w, int h)
			{
				Look.box(g, 0, 0, w, h, Look.RADIUS, hovered ? Look.TILE_HI : Look.TILE, hovered ? Look.LINE : null);
				Look.text(g, Look.FIGURE, colour, number, 10, 28);
				Look.text(g, Look.SMALL, Look.MUTED, Look.cut(Look.SMALL, label, w - 18), 10, 45);
				if (picture != null)
				{
					picture.paintIcon(this, g, w - 21 - picture.getIconWidth() / 2, 20 - picture.getIconHeight() / 2);
				}
				if (progress >= 0)
				{
					Look.bar(g, 10, 54, w - 20, 3, progress, progress >= 1 ? Look.GOOD : null);
				}
			}
		};
		icon.accept(p::picture);
		p.setToolTipText("Open " + opens);
		return p;
	}

	/* ---- the bright card */

	/** Where the player is on the way: the place, the step to do now, and how far along they are. */
	private JComponent routeCard(SiteSends.Shown sent)
	{
		RouteProgress at = sent.progress == null ? new RouteProgress(null, sent.route, "", 0, 0) : sent.progress;
		boolean run = at.run != null;
		JPanel card = bright();
		Press head = brightHead(run ? at.run : "Route on", at.total == 0 ? "" : run ? at.done + " of " + at.total
			: "Step " + Math.min(at.total, at.done + 1) + " of " + at.total, at, null, null);
		if (run)
		{
			head.picture(panel.farmingIcon(PICTURE));
		}
		else
		{
			panel.placeIcon(at.place, PICTURE, head::picture);
		}
		card.add(head);
		Press clear = Press.button("Clear", panel.clearRoute);
		clear.setToolTipText("Take it off your map and game screen");
		if (sent.setup == null)
		{
			card.add(padded(clear));
			return card;
		}
		Press bank = Press.main("Show in bank", panel.openSetup);
		bank.setToolTipText(sent.setup + ": in your bank now, or the next time you open it");
		card.add(padded(beside(bank, clear, 58)));
		return card;
	}

	/** What to bring on the run: what isn't with the player and where it is, or all of it. */
	private void toBring(List<JComponent> out, List<RunBag.Row> bag)
	{
		if (bag.isEmpty())
		{
			return;
		}
		List<RunBag.Row> missing = bag.stream().filter(RunBag.Row::missing).collect(Collectors.toList());
		out.add(GoalsPanel.head(missing.isEmpty() ? "You have everything for the run" : "Still to bring, " + missing.size() + " of " + bag.stream().filter(r -> r.kind != RunBag.Kind.REMINDER).count(),
			allItems ? "Show less" : "Show all", () -> {
				allItems = !allItems;
				panel.redraw();
			}));
		List<RunBag.Row> shown = allItems ? bag : missing;
		if (!shown.isEmpty())
		{
			out.add(lines(shown.stream().map(this::itemLine)));
		}
	}

	private JComponent itemLine(RunBag.Row r)
	{
		boolean with = r.where == RunBag.Where.WITH_YOU;
		Color colour = with ? Look.GOOD : r.where == RunBag.Where.NOWHERE ? Look.BAD : r.where.name().endsWith("VAULT") ? Look.FLAME : Look.MUTED;
		boolean rune = r.kind == RunBag.Kind.RUNE;
		JComponent line = panel.cropLine(r.item, (r.now() > 1 ? r.now() + " x " + r.name : r.name) + (rune ? ", in your rune pouch" : ""), GoalsPanel.CROP_TEXT + OUT, 2,
			GoalsPanel.value(r.where.label, colour, with));
		line.setToolTipText(GoalsPanel.tip(r.name, rune && r.missing() ? WHERE.get(r.where) + ", and put it in your rune pouch" : WHERE.get(r.where)));
		return line;
	}

	private static final Map<RunBag.Where, String> WHERE = Map.of(
		RunBag.Where.WITH_YOU, "You have this with you",
		RunBag.Where.LEPRECHAUN, "The tool leprechaun beside the patches may have it",
		RunBag.Where.OPTIONAL, "Only if you want to pay the gardener to look after what you plant",
		RunBag.Where.BANK, "Take it from your bank",
		RunBag.Where.VAULT, "Take it from the seed vault in the Farming Guild",
		RunBag.Where.MAYBE_VAULT, "Not in your bank. Look in the seed vault in the Farming Guild",
		RunBag.Where.NOWHERE, "Not in your bank or your bag");

	/** Every stop of the run in order, with the ones that are done and the one they're on. */
	private void stops(List<JComponent> out, List<SentRun.Row> stops)
	{
		if (stops.isEmpty())
		{
			return;
		}
		List<JComponent> all = new ArrayList<>();
		String part = null;
		for (SentRun.Row s : stops)
		{
			if (s.part != null && !s.part.equals(part))
			{
				part = s.part;
				all.add(GoalsPanel.head(part, null, null));
			}
			JPanel line = GoalsPanel.clear(new BorderLayout(6, 0));
			JComponent value = GoalsPanel.value(s.done ? "Done" : s.now ? "Now" : s.skipped ? "Skipped" : "", s.done ? Look.GOOD : s.now ? Look.FLAME : Look.MUTED, s.done);
			line.add(new GoalsPanel.Wrap(s.name, Look.BODY, s.now ? Look.FG : s.done || s.skipped ? Look.MUTED : Look.FG_2,
				GoalsPanel.CROP_TEXT + OUT - value.getPreferredSize().width, 2), BorderLayout.CENTER);
			line.add(value, BorderLayout.EAST);
			line.setToolTipText(GoalsPanel.tip(s.name, s.todo));
			all.add(line);
		}
		out.add(GoalsPanel.head("Your route", null, null));
		out.add(lines(all.stream()));
	}

	private static JComponent lines(Stream<JComponent> of)
	{
		JPanel tile = tile((g2, d) -> Look.box(g2, 0, 0, d.width, d.height, Look.RADIUS, Look.TILE, Look.LINE));
		JPanel lines = GoalsPanel.clear(new DynamicGridLayout(0, 1, 0, 5));
		lines.setBorder(new EmptyBorder(10, 10, 0, 10));
		of.forEach(lines::add);
		tile.add(lines);
		return tile;
	}

	/** The path to a goal: the step they're on. Its steps open under it. */
	private JComponent pathCard(SentPath.View path)
	{
		JPanel card = bright();
		Press head = brightHead(path.name, path.at + 1 + " of " + path.steps.size(),
			new RouteProgress(path.name, path.now.title, path.says, path.at, path.steps.size()), openPath ? Look.Mark.OPEN : Look.Mark.NEXT, () -> {
				openPath = !openPath;
				panel.redraw();
			});
		panel.icon(path.now, PICTURE, head::picture);
		card.add(head);
		Press way = path.on ? Press.button("Hide the way", panel.clearRoute) : path.way ? Press.main("Show the way", panel.showStep) : null;
		Press guide = way != null ? Press.button("Guide", panel.openStep) : Press.main("Guide", panel.openStep);
		guide.setToolTipText("How to do this step");
		Press clear = Press.button("Clear", panel.clearPath);
		clear.setToolTipText("Stop following this path");
		card.add(padded(beside(way == null ? guide : beside(way, guide, 44), clear, 42)));
		if (openPath)
		{
			card.add(steps(path));
		}
		return card;
	}

	private JComponent steps(SentPath.View path)
	{
		return new Press(8 + path.steps.size() * 18, 0, null)
		{
			@Override
			void draw(Graphics2D g, int w, int h)
			{
				for (int i = 0; i < path.steps.size(); i++)
				{
					int y = 22 + i * 18;
					if (i < path.at)
					{
						Look.mark(g, Look.Mark.DONE, 12, y - 9, Look.GOOD);
					}
					Look.text(g, Look.SMALL, i < path.at ? Look.MUTED : i == path.at ? Look.FLAME : Look.FG_2,
						Look.cut(Look.SMALL, path.steps.get(i), w - 38), 28, y);
				}
			}
		};
	}

	/** The path while they're on their way somewhere else. */
	private JComponent pathRow(SentPath.View path)
	{
		GoalsPanel.Card c = card(0, 20, path.now.title, "Step " + (path.at + 1) + " of " + path.steps.size() + ", " + path.name, panel.openStep);
		c.icon = l -> panel.icon(path.now, 20, l::setIcon);
		c.tooltip = GoalsPanel.tip(path.now.title, path.says);
		c.menu = new JPopupMenu();
		c.menu.add(GoalsPanel.item("Stop following this path", panel.clearPath));
		return panel.card(c);
	}

	/** The top of a bright card: what it's for and how far along, where they are now, and what to do there. */
	private static Press brightHead(String label, String count, RouteProgress at, Look.Mark chevron, Runnable open)
	{
		Press head = new Press(at.total == 0 ? 74 : 90, Look.RADIUS, open)
		{
			@Override
			void draw(Graphics2D g, int w, int h)
			{
				if (picture != null)
				{
					picture.paintIcon(this, g, 10 + (PICTURE - picture.getIconWidth()) / 2, 12 + (PICTURE - picture.getIconHeight()) / 2);
				}
				double right = w - 10 - Look.width(Look.SMALL, count);
				Look.text(g, Look.SMALL, Look.FLAME, Look.cut(Look.SMALL, label, right - 58 - 6), 58, 20);
				Look.text(g, Look.SMALL, Look.FG_2, count, right, 20);
				Look.text(g, Look.FIGURE, Look.FG, Look.cut(Look.FIGURE, at.place, w - (chevron == null ? 68 : 84)), 58, 39);
				if (chevron != null)
				{
					Look.mark(g, chevron, w - 20, 28, Look.FG_2);
				}
				int y = 55;
				for (String line : Look.wrap(Look.SMALL, at.step, w - 68, 2))
				{
					Look.text(g, Look.SMALL, Look.FG_2, line, 58, y);
					y += 14;
				}
				if (at.total > 0)
				{
					Look.pieces(g, 10, 79, w - 20, 4, 4, Look.LEFT, at);
				}
			}
		};
		head.setToolTipText(at.step.isEmpty() ? null : GoalsPanel.tip(at.place, at.step));
		return head;
	}

	private JComponent runCard(PatchGroups.Group g, GoalsPanel.Extras x)
	{
		boolean open = g.key.equals(openRun);
		JPanel card = bright();
		GoalsPanel.Card c = summary(g.name, g.ready == 1 ? "1 patch ready" : g.ready + " patches ready", g.itemId, () -> toggle(g));
		c.chevron = open ? Look.Mark.OPEN : Look.Mark.NEXT;
		c.menu = runMenu(g);
		card.add(panel.card(c));
		Press start = Press.main("Start run", () -> panel.startRun(g));
		start.setToolTipText("Shows the way, stop by stop" + (g.saved ? ", with its gear as a bank tab" : ""));
		card.add(padded(beside(start, Press.button("Stops", () -> toggle(g)), 62)));
		if (open)
		{
			inside(card, g, x);
		}
		return card;
	}

	private JComponent dayCard(long due)
	{
		JPanel card = bright();
		Runnable open = () -> panel.open(GoalsPanel.DAILIES);
		card.add(panel.card(summary("Daily tasks", due + " to claim", ItemID.GIANT_STOPWATCH, open)));
		card.add(padded(Press.main("See them", open)));
		return card;
	}

	private GoalsPanel.Card summary(String title, String sub, int item, Runnable open)
	{
		GoalsPanel.Card c = card(item, 28, title, sub, open);
		c.subColour = Look.FG_2;
		c.bare = true;
		return c;
	}

	private GoalsPanel.Card card(int item, int size, String title, String sub, Runnable open)
	{
		GoalsPanel.Card c = new GoalsPanel.Card();
		c.icon = panel.cropIcon(item);
		c.iconSize = size;
		c.title = title;
		c.sub = sub;
		c.chevron = Look.Mark.NEXT;
		c.click = open;
		return c;
	}

	/* ---- rows */

	private void toggle(PatchGroups.Group g)
	{
		openRun = g.key.equals(openRun) ? "" : g.key;
		panel.redraw();
	}

	private JPopupMenu runMenu(PatchGroups.Group g)
	{
		JPopupMenu m = new JPopupMenu();
		String pin = Favourites.runPin(g.key);
		m.add(panel.pinItem(pin, "", panel.pinned(pin)));
		m.add(GoalsPanel.item(panel.favourites(Favourites.HIDDEN_RUNS).contains(g.key) ? "Show on the first page" : "Hide from the first page", () -> panel.hideRun(g.key)));
		m.add(GoalsPanel.item(g.saved ? "Edit on the website" : OwnRuns.own(g.key) ? "Edit run" : "Set up a run from this", () -> {
			if (g.saved)
			{
				LinkBrowser.browse(FARM_PAGE);
			}
			else
			{
				panel.builder.edit(g);
			}
		}));
		return m;
	}

	/** A run's row with its places under it, on the same tile. */
	private JComponent openRow(PatchGroups.Group g, GoalsPanel.Extras x)
	{
		JPanel tile = tile((g2, d) -> Look.box(g2, 0, 0, d.width, d.height, Look.RADIUS, Look.TILE, Look.LINE));
		GoalsPanel.Card c = runData(g, true, () -> toggle(g));
		c.bare = true;
		tile.add(panel.card(c));
		if (g.start())
		{
			tile.add(padded(Press.main("Start run", () -> panel.startRun(g))));
		}
		inside(tile, g, x);
		return tile;
	}

	/** A run's stops in order (each patch by name when it has only one), then its own page and editing or hiding it. */
	private void inside(JPanel tile, PatchGroups.Group g, GoalsPanel.Extras x)
	{
		Map<String, List<GoalsPanel.PatchView>> places = new LinkedHashMap<>();
		for (FarmPlan.Stop s : g.stops)
		{
			String place = places.size() + 1 + ". " + s.name;
			if (g.stops.size() > 1)
			{
				places.put(place, new ArrayList<>());
			}
			x.every().stream().filter(p -> s.ids.contains(p.id))
				.forEach(p -> places.computeIfAbsent(g.stops.size() > 1 ? place : p.name.isEmpty() ? p.crop : p.name, k -> new ArrayList<>()).add(p));
		}
		JPanel lines = GoalsPanel.clear(new DynamicGridLayout(0, 1, 0, 5));
		lines.setBorder(new EmptyBorder(places.isEmpty() ? 0 : 6, 39 - OUT, 0, 10));
		places.forEach((place, at) -> lines.add(placeLine(place, at)));
		tile.add(lines);
		JPanel quiet = GoalsPanel.clear(new GridLayout(1, 2, 6, 0));
		quiet.setBorder(new EmptyBorder(8, 10, 0, 10));
		Press route = Press.button("Full route", null, 26, () -> panel.openRun(g.key, g.name));
		route.setToolTipText("Each stop with its teleport and patches");
		quiet.add(route);
		if (OwnRuns.own(g.key))
		{
			quiet.add(Press.button("Edit run", null, 26, () -> panel.builder.edit(g)));
			tile.add(quiet);
			return;
		}
		Press hide = Press.button("Hide run", null, 26, () -> panel.hideRun(g.key));
		hide.setToolTipText("Take it off this page. Choose, above, brings it back.");
		quiet.add(hide);
		tile.add(quiet);
	}

	/* How much further left than a row's text the places start, for their longer names. */
	private static final int OUT = 27;

	private JComponent placeLine(String place, List<GoalsPanel.PatchView> at)
	{
		long ready = at.stream().filter(p -> p.ready).count();
		GoalsPanel.PatchView first = at.stream().filter(p -> p.ready).findFirst().orElse(
			at.stream().filter(p -> p.attention).findFirst().orElse(at.stream().filter(p -> "growing".equals(p.state)).findFirst().orElse(at.get(0))));
		JComponent line = panel.cropLine(first.itemId, place, GoalsPanel.CROP_TEXT + OUT, 2,
			GoalsPanel.value(ready > 1 ? ready + " ready" : first.status, GoalsPanel.stateColour(first.ready, first.attention, Look.MUTED), first.ready));
		line.setToolTipText(GoalsPanel.tip(place, at.stream().map(p -> p.crop + ": " + p.status).collect(Collectors.joining(", "))));
		return line;
	}

	/** A run's row: how many are ready, or how long until one is, and Start while it's shut. */
	GoalsPanel.Card runData(PatchGroups.Group g, boolean open, Runnable toggle)
	{
		GoalsPanel.Card c = card(g.itemId, 20, g.name, "", toggle);
		c.chevron = open ? Look.Mark.OPEN : Look.Mark.NEXT;
		c.menu = runMenu(g);
		if (g.ready > 0)
		{
			c.sub = g.ready + " ready";
			c.subColour = Look.GOOD;
		}
		else
		{
			c.value = g.wait;
			c.valueColour = Look.MUTED;
		}
		c.play = open || !g.start() ? null : () -> panel.startRun(g);
		if (g.attention > 0)
		{
			c.sub = (c.sub.isEmpty() ? "" : c.sub + ", ") + g.attention + (g.attention == 1 ? " needs care" : " need care");
			c.subColour = g.ready > 0 ? Look.GOOD : Look.BAD;
		}
		return c;
	}

	/** A gear setup or a whole bank from the website, when it isn't on the route's own card. */
	private void sent(List<JComponent> out, SiteSends.Shown sent, boolean route)
	{
		if (sent.setup != null && !route)
		{
			out.add(bankRow(sent.setup, "Show this setup in your bank", panel.openSetup));
		}
		if (sent.bank != null)
		{
			out.add(bankRow("Your bank layout", "Show " + sent.bank, panel.openBank));
		}
	}

	private JComponent bankRow(String title, String sub, Runnable open)
	{
		GoalsPanel.Card c = card(ItemID.BANK_FILLER, 20, title, sub, open);
		c.tooltip = "In your bank now, or the next time you open it";
		return panel.card(c);
	}

	/* ---- layout */

	private static JPanel bright()
	{
		return tile((g, d) -> Look.bright(g, d.width, d.height));
	}

	/** A card that parts are put on, with what's drawn behind them. */
	private static JPanel tile(BiConsumer<Graphics2D, Dimension> behind)
	{
		JPanel p = new JPanel(new DynamicGridLayout(0, 1, 0, 0))
		{
			@Override
			protected void paintComponent(Graphics g)
			{
				Graphics2D g2 = (Graphics2D) g.create();
				Look.smooth(g2);
				behind.accept(g2, getSize());
				g2.dispose();
			}
		};
		p.setOpaque(false);
		p.setBorder(new EmptyBorder(0, 0, 10, 0));
		return p;
	}

	private static JComponent across(JComponent a, JComponent b)
	{
		JPanel p = GoalsPanel.clear(new GridLayout(1, 2, 4, 0));
		p.add(a);
		p.add(b);
		return p;
	}

	/** Two buttons: the main one takes the room the other leaves. */
	static JComponent beside(JComponent main, JComponent other, int width)
	{
		JPanel p = GoalsPanel.clear(new BorderLayout(6, 0));
		other.setPreferredSize(new Dimension(width, main.getPreferredSize().height));
		p.add(main, BorderLayout.CENTER);
		p.add(other, BorderLayout.EAST);
		return p;
	}

	private static JComponent padded(JComponent c)
	{
		JPanel p = GoalsPanel.clear(new BorderLayout());
		p.setBorder(new EmptyBorder(0, 10, 0, 10));
		p.add(c);
		return p;
	}

	private static JComponent gap(int height)
	{
		return new Press(height, 0, null)
		{
			@Override
			void draw(Graphics2D g, int w, int h)
			{
			}
		};
	}
}
