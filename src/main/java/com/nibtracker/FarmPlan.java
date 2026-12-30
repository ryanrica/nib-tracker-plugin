package com.nibtracker;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.runelite.api.coords.WorldPoint;

/**
 * The way round any set of patches as one farm run: patches beside one another are one stop, the stops that use up the most
 * saplings and bird houses go first, as those don't stack, but after Hespori, which is a fight with its own gear, then in the order Nib Tracker plans one run over every kind of patch.
 * A stop a short walk from another comes right after it. Pure, so it can be tested.
 */
final class FarmPlan
{
	static final String BIRD_HOUSE = "birdhouse", HESPORI = "hespori";

	/** Patches done from one spot: what it's called, where it is, and which they are. */
	static final class Stop
	{
		String name;
		final WorldPoint place;
		final List<String> ids = new ArrayList<>();
		/* Its place in the one run over every kind of patch. */
		private final double order;

		private Stop(String name, WorldPoint place, double order)
		{
			this.name = name;
			this.place = place;
			this.order = order;
		}
	}

	/* Tiles: between patches of one stop, between stops done one after the other, and what's walked rather than teleported. */
	private static final int BESIDE = 40, NEAR = 110, WALK = 75;

	/* The kinds planted from something that doesn't stack, a square of the bag each. */
	private static final Set<String> ONE_EACH = Set.of("tree", "fruit_tree", "hardwood", "calquat", "celastrus", "redwood", "crystal_tree", BIRD_HOUSE);

	/* Each patch's stop, by "region|kind", or by its whole id where one kind is in two places. */
	private final Map<String, Stop> places = new HashMap<>();

	private FarmPlan()
	{
	}

	/** Reads farm_places.json from the jar. Call once, off the client thread. */
	static FarmPlan load(Gson gson)
	{
		try (InputStream in = Objects.requireNonNull(FarmPlan.class.getResourceAsStream("farm_places.json"));
			Reader r = new InputStreamReader(in, StandardCharsets.UTF_8))
		{
			FarmPlan plan = new FarmPlan();
			int n = 0;
			for (JsonElement e : gson.fromJson(r, JsonArray.class))
			{
				JsonArray a = e.getAsJsonArray();
				Stop at = new Stop(a.get(0).getAsString(), new WorldPoint(a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()), ++n);
				for (int i = 4; i < a.size(); i++)
				{
					plan.places.put(a.get(i).getAsString(), at);
				}
			}
			return plan;
		}
		catch (IOException e)
		{
			throw new IllegalStateException("farm_places.json can't be read", e);
		}
	}

	/** What a patch's place is called, which players know better than its region: Hosidius rather than Kourend. */
	String called(String id)
	{
		Stop at = place(id);
		return BIRD_HOUSE.equals(kind(id)) ? name(id) : at == null ? region(id) : at.name;
	}

	/** Where a patch is, or null for one that's in no run, such as a compost bin. */
	private Stop place(String id)
	{
		return places.getOrDefault(id, places.get(region(id) + "|" + kind(id)));
	}

	/** The stops for these patches, in the order to do them. */
	List<Stop> stops(Collection<String> ids, List<Routines.Patch> farm)
	{
		List<Stop> left = new ArrayList<>();
		Map<String, Double> order = order(ids, farm);
		List<String> sorted = order.keySet().stream().sorted(Comparator.comparing((String id) -> order.get(id)).thenComparing(id -> id)).collect(Collectors.toList());
		for (String id : sorted)
		{
			Stop at = place(id);
			Stop stop = left.stream().filter(s -> region(s.ids.get(0)).equals(region(id)) && fight(s) == HESPORI.equals(kind(id)) && s.place.distanceTo(at.place) <= BESIDE).findFirst().orElse(null);
			if (stop == null)
			{
				stop = new Stop(HESPORI.equals(kind(id)) ? "Hespori" : at.name, at.place, order.get(id));
				left.add(stop);
			}
			stop.name = stop.name.equals(at.name) || HESPORI.equals(kind(id)) ? stop.name : region(id);
			stop.ids.add(id);
		}
		left.sort(Comparator.comparing((Stop s) -> !fight(s)).thenComparingLong(s -> -s.ids.stream().filter(p -> ONE_EACH.contains(kind(p))).count()));
		List<Stop> out = new ArrayList<>();
		while (!left.isEmpty())
		{
			Stop last = out.isEmpty() ? null : out.get(out.size() - 1);
			Stop near = last == null ? null : left.stream().min(Comparator.comparingInt(s -> Mushtrees.steps(last.place, s.place))).orElse(null);
			Stop next = near != null && Mushtrees.steps(last.place, near.place) <= NEAR ? near : left.get(0);
			left.remove(next);
			out.add(next);
		}
		return out;
	}

	private static boolean fight(Stop s)
	{
		return HESPORI.equals(kind(s.ids.get(0)));
	}

	/** Those stops as a run to follow. With no id, as the website doesn't know it. */
	SentRun run(String name, Collection<String> ids, List<Routines.Patch> farm, long now)
	{
		return new SentRun("", name, route(ids, farm, now));
	}

	/** Those stops with the way to each and what to do there: none for no patches, which is no run. */
	List<SentRun.Stop> route(Collection<String> ids, List<Routines.Patch> farm, long now)
	{
		List<SentRun.Stop> out = new ArrayList<>();
		Stop last = null;
		for (Stop s : stops(ids, farm))
		{
			Map<String, List<String>> kinds = new LinkedHashMap<>();
			s.ids.forEach(p -> kinds.computeIfAbsent(kind(p), k -> new ArrayList<>()).add(p));
			List<String> jobs = new ArrayList<>();
			List<String[]> patches = new ArrayList<>();
			kinds.forEach((kind, of) -> {
				jobs.add(job(kind, of, farm, now));
				List<String> patch = new ArrayList<>(Arrays.asList(region(of.get(0)), kind));
				of.forEach(p -> patch.add(name(p)));
				patches.add(patch.toArray(new String[0]));
			});
			if (fight(s))
			{
				jobs.add("Then bank your fighting gear before the rest");
			}
			boolean walk = last != null && (last.place.distanceTo(s.place) <= WALK || last.order == s.order);
			out.add(new SentRun.Stop(s.name, s.place, walk ? null : way(s, farm), jobs, patches, null));
			last = s;
		}
		return out;
	}

	/* The teleport the website picked for one of the stop's patches, or null for none known. */
	private static RouteSteps.Way way(Stop s, List<Routines.Patch> farm)
	{
		return farm.stream().filter(p -> !p.travel.isEmpty() && s.ids.stream().anyMatch(id -> beside(id, p))).findFirst()
			.map(p -> {
				RouteSteps.Way pendant = Mushtrees.pendant(p.travel);
				return pendant != null && Mushtrees.island(s.place) ? pendant
					: new RouteSteps.Way(p.travel, s.place, p.travelHow.isEmpty() ? Collections.emptyList() : Collections.singletonList(p.travelHow));
			}).orElse(null);
	}

	/**
	 * Where each patch goes in the run, for those with a place. The website numbers the stops RuneLite has patches at; any
	 * other goes after the one before it in farm_places.json, which has every place in that order.
	 */
	private Map<String, Double> order(Collection<String> ids, List<Routines.Patch> farm)
	{
		Map<String, Double> stops = new HashMap<>();
		TreeMap<Double, Double> numbered = new TreeMap<>();
		for (Routines.Patch p : farm)
		{
			if (p.stop > 0)
			{
				stops.merge(p.region + "|" + p.kind, (double) p.stop, Math::min);
				Stop at = place(p.id());
				if (at != null)
				{
					numbered.merge(at.order, (double) p.stop, Math::min);
				}
			}
		}
		Map<String, Double> out = new HashMap<>();
		for (String id : ids)
		{
			Stop at = place(id);
			if (at != null)
			{
				Map.Entry<Double, Double> before = numbered.floorEntry(at.order);
				out.put(id, stops.getOrDefault(region(id) + "|" + kind(id), (before == null ? 0 : before.getValue()) + at.order / 1000));
			}
		}
		return out;
	}

	private static boolean beside(String id, Routines.Patch p)
	{
		return region(id).equals(p.region) && kind(id).equals(p.kind);
	}

	/** What to do with one kind of patch at a stop: "Yew: check, clear and replant". */
	private static String job(String kind, List<String> ids, List<Routines.Patch> farm, long now)
	{
		List<Routines.Patch> ps = farm.stream().filter(p -> ids.contains(p.id())).collect(Collectors.toList());
		if (BIRD_HOUSE.equals(kind))
		{
			return (ids.size() == 1 ? "Bird house" : ids.size() + " bird houses") + ": empty, rebuild and add seeds";
		}
		if (HESPORI.equals(kind))
		{
			return "Hespori: fight it once it's grown, then plant its seed";
		}
		boolean unseen = ps.stream().anyMatch(p -> "unknown".equals(p.state));
		List<String> crops = ps.stream().map(FarmRows::title).distinct().collect(Collectors.toList());
		String label = ps.isEmpty() ? "Patch" : ps.get(0).kindLabel, what = crops.size() == 1 ? crops.get(0) : label;
		if (ps.stream().anyMatch(p -> FarmRows.ready(p, now)))
		{
			return what + (PICKED.contains(kind) ? ": pick" : CHECKED.contains(kind) ? ": check, clear and replant" : ": harvest and replant");
		}
		return ps.stream().anyMatch(Routines.Patch::needsAttention) ? what + ": cure, or clear and replant"
			: unseen ? what + ": harvest if ready, then plant"
			: ps.stream().anyMatch(p -> "growing".equals(p.state)) ? what + ": leave it growing" : label + ": plant";
	}

	/* Grow back by themselves; have their health checked before they're cut down. */
	private static final List<String> PICKED = Arrays.asList("bush", "cactus");
	private static final List<String> CHECKED = Arrays.asList("tree", "fruit_tree", "hardwood", "calquat", "crystal_tree", "redwood");

	/* A patch's id is "region|name|kind" (see Routines.Patch). */
	private static String region(String id)
	{
		return id.substring(0, id.indexOf('|'));
	}

	private static String name(String id)
	{
		return id.substring(id.indexOf('|') + 1, id.lastIndexOf('|'));
	}

	private static String kind(String id)
	{
		return id.substring(id.lastIndexOf('|') + 1);
	}
}
