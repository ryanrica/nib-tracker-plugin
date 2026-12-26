package com.nibtracker;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import net.runelite.client.util.LinkBrowser;

/**
 * Putting a farm run together in the panel: its name, where it shows, and any patches at all, by kind or one at a time. It's
 * drawn in the list like the other pickers, and keeps what's typed until it's saved. Swing thread only.
 */
final class RunBuilder
{
	/* The panel's picker while this is open. */
	static final String PICK = "New run";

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
	/* The run being changed, or null for a new one; whether Delete was pressed once, and Save with nothing ticked. */
	private String id;
	private boolean sure;
	private boolean nothing;
	/* What can be ticked, as last drawn. */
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

	/** A new run, with these patches ticked. */
	void open(Collection<String> patches)
	{
		open(null, "", patches, true, false);
	}

	/** One of the player's own runs, or a new one from the patches of another. */
	void edit(PatchGroups.Group g)
	{
		if (!OwnRuns.own(g.key))
		{
			open(g.patches);
			return;
		}
		open(g.key, g.name, g.patches, !panel.favourites(Favourites.HIDDEN_RUNS).contains(g.key), panel.pinned(Favourites.runPin(g.key)));
	}

	private void open(String id, String called, Collection<String> patches, boolean onFirst, boolean onScreen)
	{
		this.id = id;
		sure = nothing = false;
		name.setText(called);
		first.setSelected(onFirst);
		screen.setSelected(onScreen);
		panel.openPicker("", PICK, patches.stream().filter(p -> !FarmGroups.CONTRACT_ID.equals(p)).collect(Collectors.toList()));
	}

	List<JComponent> parts(GoalsPanel.Extras x)
	{
		offered = new ArrayList<>();
		x.patches.stream().filter(p -> !PatchGroups.COMPOST.equals(p.kind)).forEach(offered::add);
		x.birdHouses.stream().filter(b -> offered.stream().noneMatch(p -> p.id.equals(b))).forEach(b -> offered.add(birdHouse(b)));
		List<JComponent> out = new ArrayList<>();
		out.add(GoalsPanel.head(id == null ? "New farm run" : "Edit farm run", "Cancel", panel::closePicker));
		out.add(name);
		out.add(first);
		out.add(screen);
		if (nothing && panel.picked.isEmpty())
		{
			out.add(GoalsPanel.note("Tick at least one patch first."));
		}
		out.addAll(panel.patchPicker(offered, null, "Save", ids -> save()));
		if (id == null)
		{
			out.add(Press.button("Make it on the website, with gear", Look.Mark.SITE, 30, () -> LinkBrowser.browse(HomePage.FARM_PAGE)));
		}
		else
		{
			out.add(Press.button(sure ? "Press again to delete it" : "Delete run", this::delete));
		}
		return out;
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

	private static GoalsPanel.PatchView birdHouse(String id)
	{
		String[] at = id.split("\\|");
		GoalsPanel.PatchView p = new GoalsPanel.PatchView(at[0], "", "", "", "", false, 0);
		p.id = id;
		p.name = at[1];
		p.kind = at[2];
		p.kindLabel = "Bird houses";
		return p;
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
