package com.nibtracker;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import net.runelite.client.util.LinkBrowser;

/**
 * Putting a farm run together in the panel: its name, where it shows, and any patches at all, planted or not. It's
 * drawn in the list like the other pickers, and keeps what's typed until it's saved. Swing thread only.
 */
final class RunBuilder
{
	/* The panel's picker while this is open. */
	static final String PICK = "New run";
	/* How many stops show before the rest are asked for. */
	private static final int STOPS = 5;

	private final GoalsPanel panel;
	private final JTextField name = new JTextField()
	{
		@Override
		protected void paintComponent(Graphics g)
		{
			super.paintComponent(g);
			if (getText().isEmpty())
			{
				Graphics2D g2 = (Graphics2D) g.create();
				Look.smooth(g2);
				Look.text(g2, Look.BODY, Look.MUTED, Look.cut(Look.BODY, named(), getWidth() - 18), 9, 19);
				g2.dispose();
			}
		}
	};
	private final JCheckBox first = GoalsPanel.tickBox("Show on the first page", Look.BODY, 6);
	private final JCheckBox screen = GoalsPanel.tickBox("Show on the game screen", Look.BODY, 6);
	/* The run being changed, or null for a new one; whether Delete was pressed once, and Save with nothing in it. */
	private String id;
	private boolean sure;
	private boolean nothing;
	/* The kinds pressed, which stay so with all their places taken out, and whether every stop is listed. */
	private final Set<String> kinds = new HashSet<>();
	private boolean everyStop;
	/* What can go in a run, as last drawn. */
	private List<GoalsPanel.PatchView> offered = Collections.emptyList();

	RunBuilder(GoalsPanel panel)
	{
		this.panel = panel;
		name.setFont(Look.BODY);
		name.setForeground(Look.FG);
		name.setCaretColor(Look.FG);
		name.setBackground(Look.TILE);
		name.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Look.LINE), new EmptyBorder(6, 8, 6, 8)));
	}

	/** A new run, with these patches in it. */
	void open(Collection<String> patches)
	{
		open(null, "", patches, true, false);
	}

	/** One of the player's own runs, or a new one with every patch of the kinds in another. */
	void edit(PatchGroups.Group g)
	{
		if (OwnRuns.own(g.key))
		{
			open(g.key, g.name, g.patches, !panel.favourites(Favourites.HIDDEN_RUNS).contains(g.key), panel.pinned(Favourites.runPin(g.key)));
			return;
		}
		List<GoalsPanel.PatchView> every = panel.patches();
		Set<String> of = every.stream().filter(p -> g.patches.contains(p.id)).map(p -> p.kind).collect(Collectors.toSet());
		open(every.stream().filter(p -> of.contains(p.kind)).map(p -> p.id).collect(Collectors.toList()));
	}

	private void open(String id, String called, Collection<String> patches, boolean onFirst, boolean onScreen)
	{
		this.id = id;
		sure = nothing = everyStop = false;
		name.setText(called);
		first.setSelected(onFirst);
		screen.setSelected(onScreen);
		kinds.clear();
		patches.stream().filter(p -> !FarmGroups.CONTRACT_ID.equals(p)).forEach(p -> kinds.add(p.substring(p.lastIndexOf('|') + 1)));
		panel.openPicker("", PICK, patches.stream().filter(p -> !FarmGroups.CONTRACT_ID.equals(p)).collect(Collectors.toList()));
	}

	/** Press the kinds, take places out of them, see the way round, save. */
	List<JComponent> parts(GoalsPanel.Extras x)
	{
		offered = x.every().stream().filter(p -> !PatchGroups.COMPOST.equals(p.kind)).collect(Collectors.toList());
		List<JComponent> out = new ArrayList<>();
		out.add(GoalsPanel.head(id == null ? "Set up a run" : "Change this run", "Cancel", panel::closePicker));
		if (id == null)
		{
			out.addAll(gear());
		}
		out.add(name);
		out.add(GoalsPanel.head("1. Press what you want in it", null, null));
		out.add(panel.kindTiles(GoalsPanel.kinds(offered), kinds, Collections.emptyMap(), this::press));
		if (!kinds.isEmpty())
		{
			out.add(GoalsPanel.head("2. Take out any places", null, null));
			out.addAll(panel.patchPicker(offered.stream().filter(p -> kinds.contains(p.kind)).collect(Collectors.toList()), null, null, null));
		}
		List<SentRun.Stop> stops = x.route.apply(new ArrayList<>(panel.picked));
		if (!stops.isEmpty())
		{
			out.add(GoalsPanel.head("3. Your route, " + (stops.size() == 1 ? "1 stop" : stops.size() + " stops"), null, null));
			int shown = everyStop || stops.size() <= STOPS + 1 ? stops.size() : STOPS;
			out.add(GoalsPanel.lines(IntStream.range(0, shown).boxed().collect(Collectors.toMap(i -> i + 1 + ". " + stops.get(i).name,
				i -> String.join("\n", stops.get(i).jobs), (a, b) -> a, LinkedHashMap::new))));
			if (shown < stops.size())
			{
				out.add(Press.button(stops.size() - shown + " more stops", null, 26, () -> {
					everyStop = true;
					panel.redraw();
				}));
			}
		}
		out.add(first);
		out.add(screen);
		if (nothing && panel.picked.isEmpty())
		{
			out.add(GoalsPanel.note("Press at least one kind first."));
		}
		out.add(Press.main("Save run", this::save));
		if (id != null)
		{
			out.add(Press.button(sure ? "Press again to delete it" : "Delete run", this::delete));
			out.addAll(gear());
		}
		return out;
	}

	/** Where a run gets its gear, which one put together here hasn't got. */
	static List<JComponent> gear()
	{
		return Arrays.asList(GoalsPanel.note("Want your gear with it? Set the run up on the website and both are sent here, the gear as a bank tab."),
			Press.button("Set it up on the website", Look.Mark.SITE, 30, () -> LinkBrowser.browse(HomePage.FARM_PAGE)));
	}

	/** Puts every patch of a kind in, or takes them all out. */
	private void press(String kind)
	{
		List<String> of = offered.stream().filter(p -> kind.equals(p.kind)).map(p -> p.id).collect(Collectors.toList());
		if (kinds.remove(kind))
		{
			panel.picked.removeAll(of);
		}
		else
		{
			kinds.add(kind);
			panel.picked.addAll(of);
		}
		panel.redraw();
	}

	private void save()
	{
		if (panel.picked.isEmpty())
		{
			nothing = true;
			panel.redraw();
			return;
		}
		panel.goals.saveRun(id, name.getText().trim().isEmpty() ? named() : name.getText(), panel.picked, first.isSelected(), screen.isSelected());
		panel.closePicker();
	}

	private void delete()
	{
		if (sure)
		{
			panel.goals.deleteRun(id);
			panel.closePicker();
			return;
		}
		sure = true;
		panel.redraw();
	}

	/** What it's called when the player types nothing: "Trees and bird houses". */
	private String named()
	{
		List<String> kinds = offered.stream().filter(p -> panel.picked.contains(p.id)).map(p -> p.kindLabel).distinct().sorted().collect(Collectors.toList());
		if (kinds.isEmpty())
		{
			return "Name";
		}
		String all = PatchGroups.join(kinds);
		return all.length() <= OwnRuns.MAX_NAME ? all : kinds.get(0) + " and " + (kinds.size() - 1) + " more kinds";
	}

	/* A redraw takes the name's field out of the panel and puts it back, which loses the cursor. */

	boolean typing()
	{
		return name.isFocusOwner();
	}

	void type()
	{
		name.requestFocusInWindow();
	}
}
