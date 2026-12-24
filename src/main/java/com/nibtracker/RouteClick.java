package com.nibtracker;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.EqualsAndHashCode;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.util.Text;

/**
 * Someone or something the player clicks on the way to a place, as the website describes it: Torfinn and his Ungael option,
 * a cave, a ladder. The names come from the OSRS Wiki, so what's in the game is matched by whichever part fits best.
 */
@EqualsAndHashCode
class RouteClick
{
	/** What there is to do once the route is walked, and whom to look for to know the player is there. */
	static final class End
	{
		static final End NONE = new End(Collections.emptyList(), Collections.emptyList());

		final List<RouteClick> clicks;
		/* The boss by its name in the game, or none when it only comes out later (a raid, a wave fight). */
		final List<String> bosses;

		End(List<RouteClick> clicks, List<String> bosses)
		{
			this.clicks = Collections.unmodifiableList(clicks);
			this.bosses = Collections.unmodifiableList(bosses);
		}
	}

	/* The options that lead somewhere, for an entrance the website has no name for. */
	private static final Pattern WAY_IN = Pattern.compile("(enter|open|climb|go|pass|squeeze|jump|crawl|board|travel|quick).*");

	final String name;
	final String option;
	final WorldPoint at;
	/* The step to read, or null for one that's in the way's own steps. */
	final String say;

	RouteClick(String name, String option, WorldPoint at, String say)
	{
		this.name = plain(name);
		this.option = plain(option);
		this.at = at;
		this.say = say;
	}

	/** How well something in the game fits, by its name and the options it has: 0 when it isn't this. */
	int fit(String seen, String[] actions)
	{
		String is = seen == null ? "" : plain(seen);
		if (is.isEmpty() || is.equals("null") || actions == null || Arrays.stream(actions).allMatch(Objects::isNull))
		{
			return 0;
		}
		boolean named = !name.isEmpty() && is.equals(name);
		boolean does = Arrays.stream(actions).filter(Objects::nonNull).map(RouteClick::plain)
			.anyMatch(a -> option.isEmpty() ? name.isEmpty() && WAY_IN.matcher(a).matches() : a.equals(option));
		return (named ? 2 : 0) + (does ? 1 : 0);
	}

	private static String plain(String s)
	{
		return Text.removeTags(s).replace('\u00a0', ' ').trim().toLowerCase(Locale.ROOT);
	}
}
