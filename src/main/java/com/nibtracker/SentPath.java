package com.nibtracker;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import net.runelite.api.coords.WorldPoint;

/**
 * The way to a goal, from the website: the quests, levels and items it takes, in the order to do them. Each step is a goal of
 * its own, so it's done when that is. A step that's done is behind the player for good: an item sold since, or a bank not
 * opened yet, doesn't bring it back.
 */
@RequiredArgsConstructor
final class SentPath
{
	/** What the panel shows: the step they're on, and what the others are called. */
	@RequiredArgsConstructor
	static final class View
	{
		final String name;
		final List<String> steps;
		final int at;
		final GoalsPanel.Row now;
		final String says;
		/* Whether there's a way to show, and whether it's the route that's on. */
		final boolean way, on;

		@Override
		public String toString()
		{
			return name + " " + (at + 1) + "/" + steps.size() + " " + now.title + ": " + says + (way ? " (way)" : "") + (on ? " (on)" : "");
		}
	}

	final String id;
	final String name;
	final List<GoalProgress.Goal> steps;
	/* The step they're on, counted from 0, and how it stood when last looked at (null before that). */
	int at;
	private GoalsPanel.Row now;

	/** Looks at the step again and goes on past what's done. True when that took them further. */
	boolean look(Function<GoalProgress.Goal, GoalsPanel.Row> look)
	{
		int was = at;
		while (!over())
		{
			now = look.apply(step());
			if (!now.done)
			{
				break;
			}
			at++;
		}
		return at != was;
	}

	boolean over()
	{
		return at >= steps.size();
	}

	GoalProgress.Goal step()
	{
		return steps.get(at);
	}

	String link()
	{
		return now == null ? null : now.link;
	}

	/** Where to go for the step: a quest's start until it's started. Null when there's no one place. */
	WorldPoint place()
	{
		return started() || !step().params.has("x") ? null : SiteSends.place(step().params);
	}

	private boolean started()
	{
		return now != null && "quest".equals(step().type) && now.progress > 0;
	}

	/** {@code helper} is whether Quest Helper is on: it opens by itself for a quest that's started with it on, not for one from before. */
	View view(boolean helper, boolean on)
	{
		if (now == null || over())
		{
			return null;
		}
		String level = now.skill == null || now.detail.isEmpty() ? "" : "You're " + now.detail.split(" ")[0] + ". ";
		String says = !started() ? level + step().info : helper ? "Started. Right-click it in your quest list for Quest Helper." : "You've started it.";
		return new View(name, Collections.unmodifiableList(steps.stream().map(s -> s.title).collect(Collectors.toList())), at, now, says.trim(), place() != null, on);
	}
}
