package com.nibtracker;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.runelite.api.gameval.ItemID;

/** A boss's picture, which is its pet, or something it drops for one with no pet; and its name as it's written. */
final class BossIcon
{
	private static final Map<String, Integer> ITEMS = new HashMap<>();
	private static final Map<String, String> NAMES = new HashMap<>();

	static
	{
		boss(ItemID.ABYSSALSIRE_PET, "Abyssal Sire");
		boss(ItemID.HYDRAPET, "Alchemical Hydra");
		boss(ItemID.AMOXLIATLPET, "Amoxliatl");
		boss(ItemID.ARAXXORPET, "Araxxor");
		boss(ItemID.BARROWS_DHAROK_HEAD, "Barrows Chests", "Barrows");
		boss(ItemID.COWBOSSPET, "Brutus");
		boss(ItemID.GB_MOSS_ESSENCE, "Bryophyta");
		boss(ItemID.CALLISTO_PET, "Callisto", "Artio");
		boss(ItemID.HELL_PET, "Cerberus");
		boss(ItemID.OLMPET, "Chambers of Xeric", "Chambers of Xeric Challenge Mode");
		boss(ItemID.CHAOSELEPET, "Chaos Elemental", "Chaos Fanatic");
		boss(ItemID.SARADOMINPET, "Commander Zilyana");
		boss(ItemID.COREPET, "Corporeal Beast");
		boss(ItemID.FEDORA, "Crazy Archaeologist");
		boss(ItemID.PRIMEPET, "Dagannoth Prime", "Dagannoth Kings");
		boss(ItemID.REXPET, "Dagannoth Rex");
		boss(ItemID.SUPREMEPET, "Dagannoth Supreme");
		boss(ItemID.FOSSIL_LARGE_UNID, "Deranged Archaeologist");
		boss(ItemID.DOMPET, "Doom of Mokhaiotl");
		boss(ItemID.DUKESUCELLUSPET, "Duke Sucellus");
		boss(ItemID.BANDOSPET, "General Graardor");
		boss(ItemID.MOLEPET, "Giant Mole");
		boss(ItemID.DAWNPET, "Grotesque Guardians");
		boss(ItemID.HESPORI_SEED, "Hespori");
		boss(ItemID.HUEYPET, "Hueycoatl");
		boss(ItemID.KQPET_WALKING, "Kalphite Queen");
		boss(ItemID.KBDPET, "King Black Dragon");
		boss(ItemID.KRAKENPET, "Kraken", "Cave Kraken");
		boss(ItemID.ARMADYLPET, "Kree'arra");
		boss(ItemID.ZAMORAKPET, "K'ril Tsutsaroth");
		boss(ItemID.BLOOD_MOON_HELM, "Lunar Chests", "Moons of Peril");
		boss(ItemID.MADANGELPET, "Mad Angel");
		boss(ItemID.MAGGOTKINGPET, "Maggot King");
		boss(ItemID.TRAIL_REWARD_CASKET_MASTER, "Mimic");
		boss(ItemID.NEXPET, "Nex");
		boss(ItemID.NIGHTMAREPET, "Nightmare", "The Nightmare of Ashihama", "Phosani's Nightmare");
		boss(ItemID.HILLGIANT_BOSS_CLUB, "Obor");
		boss(ItemID.MUSPAHPET, "Phantom Muspah");
		boss(ItemID.SARACHNISPET, "Sarachnis");
		boss(ItemID.SCORPIA_PET, "Scorpia");
		boss(ItemID.SCURRIUSPET, "Scurrius");
		boss(ItemID.GRYPHONBOSSPET, "Shellbane Gryphon");
		boss(ItemID.SKOTIZOPET, "Skotizo");
		boss(ItemID.SOLHEREDITPET, "Sol Heredit", "Fortis Colosseum");
		boss(ItemID.VENENATIS_PET, "Venenatis", "Spindel");
		boss(ItemID.TEMPOROSSPET, "Tempoross");
		boss(ItemID.GAUNTLETPET, "Gauntlet", "Crystalline Hunllef");
		boss(ItemID.GAUNTLETPET_CORRUPT, "Corrupted Gauntlet", "Corrupted Hunllef");
		boss(ItemID.LEVIATHANPET, "Leviathan");
		boss(ItemID.RTBRANDAPET, "Royal Titans");
		boss(ItemID.WHISPERERPET, "Whisperer");
		boss(ItemID.VERZIKPET, "Theatre of Blood", "Theatre of Blood Hard Mode");
		boss(ItemID.SMOKEPET, "Thermonuclear Smoke Devil");
		boss(ItemID.WARDENPET_TUMEKEN, "Tombs of Amascut", "Tombs of Amascut Expert Mode", "Tombs of Amascut Expert");
		boss(ItemID.INFERNOPET, "TzKal-Zuk", "Inferno");
		boss(ItemID.JAD_PET, "TzTok-Jad", "Fight Caves", "TzHaar Fight Cave");
		boss(ItemID.VARDORVISPET, "Vardorvis");
		boss(ItemID.VETION_PET, "Vet'ion", "Calvar'ion");
		boss(ItemID.VORKATHPET, "Vorkath");
		boss(ItemID.PHOENIXPET, "Wintertodt");
		boss(ItemID.YAMAPET, "Yama");
		boss(ItemID.ZALCANOPET, "Zalcano");
		boss(ItemID.SNAKEPET, "Zulrah");
	}

	private BossIcon()
	{
	}

	private static void boss(int item, String... bosses)
	{
		for (String b : bosses)
		{
			ITEMS.put(key(b), item);
			NAMES.put(key(b), b);
		}
	}

	/** The item to draw for a boss, by the name the website or the hiscores give it; 0 for one that isn't known. */
	static int item(String boss)
	{
		return ITEMS.getOrDefault(key(boss), 0);
	}

	/** A boss's name from what the hiscores call it: "the_corrupted_gauntlet" is the Corrupted Gauntlet. */
	static String name(String boss)
	{
		return NAMES.getOrDefault(key(boss), boss.replace('_', ' '));
	}

	private static String key(String boss)
	{
		return boss.toLowerCase(Locale.ROOT).replaceFirst("^the[ _]", "").replaceAll("[^a-z]", "");
	}
}
