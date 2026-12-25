package com.nibtracker;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.MenuAction;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/**
 * The box on the game screen while a place from the website is being shown: where to, how far, and the steps; or a farm run,
 * a stop at a time. Shift and right-click clears it or goes on to the next stop; Alt-drag moves it. SentRoute works it out once a tick; this only draws it.
 */
@Singleton
class RouteOverlay extends OverlayPanel
{
	private static final int WIDTH = 190;
	private static final Color HEADING = new Color(0xD8, 0xB6, 0x6A);
	private static final Color NOW = new Color(0xFF, 0xC8, 0x3D);
	private static final Color STEP = new Color(0xF2, 0xEF, 0xE6);
	private static final Color THERE = new Color(0x6F, 0xE0, 0x8A);
	private static final Color LABEL = new Color(0x8A, 0x86, 0x7C);
	private static final Color DONE = new Color(0x74, 0x70, 0x68);

	private volatile Runnable built;
	private Runnable next = () -> { };
	/* Whether the menu offers the next stop. */
	private boolean stops;

	@Inject
	RouteOverlay(NibTrackerPlugin plugin)
	{
		super(plugin);
		setPosition(OverlayPosition.TOP_LEFT);
		panelComponent.setPreferredSize(new Dimension(WIDTH, 0));
	}

	/** What Clear on the box does. */
	void onClear(Runnable clear)
	{
		removeMenuEntry(MenuAction.RUNELITE_OVERLAY, "Clear", "Nib Tracker route");
		addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Clear", "Nib Tracker route", e -> clear.run());
	}

	/** What Next stop on the box does, while it shows a farm run. */
	void onNext(Runnable next)
	{
		this.next = next;
	}

	private void offerNext(boolean on)
	{
		if (on != stops)
		{
			stops = on;
			if (on)
			{
				addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Next stop", "Nib Tracker route", e -> next.run());
			}
			else
			{
				removeMenuEntry(MenuAction.RUNELITE_OVERLAY, "Next stop", "Nib Tracker route");
			}
		}
	}

	/** A farm run: the stop they're on, how many are done, what to do and what comes after. */
	void run(String name, String stop, String count, List<RouteSteps.Line> lines, String after)
	{
		offerNext(true);
		built = () -> {
			panelComponent.getChildren().add(TitleComponent.builder().text(name).color(HEADING).build());
			panelComponent.getChildren().add(LineComponent.builder().left(stop).leftColor(STEP).right(count).rightColor(STEP).build());
			lines.forEach(this::add);
			panelComponent.getChildren().add(LineComponent.builder().left(after).leftColor(LABEL).build());
		};
	}

	private void add(RouteSteps.Line l)
	{
		panelComponent.getChildren().add(LineComponent.builder().left(l.text).leftColor(l.done ? DONE : l.now ? NOW : STEP).build());
	}

	void show(String name, String left, List<RouteSteps.Line> lines)
	{
		offerNext(false);
		built = () -> {
			panelComponent.getChildren().add(TitleComponent.builder().text("The way to " + name).color(HEADING).build());
			panelComponent.getChildren().add(LineComponent.builder().left("Distance").leftColor(LABEL).right(left).rightColor(STEP).build());
			lines.forEach(this::add);
		};
	}

	/** In place of the steps once the player is there: green, so it doesn't pass unseen. */
	void there(String text, String next)
	{
		offerNext(false);
		built = () -> {
			panelComponent.getChildren().add(TitleComponent.builder().text(text).color(THERE).build());
			if (next != null)
			{
				panelComponent.getChildren().add(LineComponent.builder().left(next).leftColor(STEP).build());
			}
		};
	}

	void hide()
	{
		offerNext(false);
		built = null;
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		Runnable b = built;
		if (b == null)
		{
			return null;
		}
		b.run();
		return super.render(g);
	}
}
