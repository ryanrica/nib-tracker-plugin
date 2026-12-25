package com.nibtracker;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/** How far along a route or a farm run the player is, for the panel's bright card. */
@EqualsAndHashCode
@ToString
final class RouteProgress
{
	private static final Pattern COUNT = Pattern.compile("(\\d+) of (\\d+)");
	private static final Pattern NUMBER = Pattern.compile("^\\d+\\. ");

	/* The farm run's name, or null for a route to one place. */
	final String run;
	/* Where they're going now, and what to do next. */
	final String place;
	final String step;
	/* Steps or stops behind them, of how many; 0 of 0 when there's nothing to count. */
	final int done;
	final int total;

	private RouteProgress(String run, String place, String step, int done, int total)
	{
		this.run = run;
		this.place = place;
		this.step = step;
		this.done = done;
		this.total = total;
	}

	static RouteProgress route(String place, List<RouteSteps.Line> lines)
	{
		boolean choice = lines.size() > 1 && lines.get(1).text.startsWith("- ");
		int done = choice ? 0 : (int) lines.stream().filter(l -> l.done).count();
		return new RouteProgress(null, place, step(lines), done, choice || lines.size() < 2 ? 0 : lines.size());
	}

	/** {@code count} is the run's own, such as "2 of 6 done". */
	static RouteProgress run(String run, String place, String count, List<RouteSteps.Line> lines)
	{
		Matcher m = COUNT.matcher(count);
		boolean counted = m.find();
		return new RouteProgress(run, place, step(lines), counted ? Integer.parseInt(m.group(1)) : 0, counted ? Integer.parseInt(m.group(2)) : 0);
	}

	/* The line to do now, without its number; a choice of teleports in one line. */
	private static String step(List<RouteSteps.Line> lines)
	{
		RouteSteps.Line now = lines.stream().filter(l -> l.now).findFirst().orElse(null);
		if (now == null)
		{
			return "";
		}
		String choice = lines.stream().filter(l -> l.text.startsWith("- ")).map(l -> l.text.substring(2)).collect(Collectors.joining(" or "));
		return choice.isEmpty() ? unnumbered(now.text) : "Teleport: " + choice;
	}

	static boolean numbered(String line)
	{
		return NUMBER.matcher(line).find();
	}

	static String unnumbered(String line)
	{
		return NUMBER.matcher(line).replaceFirst("");
	}
}
