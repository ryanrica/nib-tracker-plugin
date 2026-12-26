package com.nibtracker;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.runelite.api.gameval.ItemID;

/** A boss's picture: its pet, which every player knows it by. */
final class BossIcon
{
	private static final Map<String, Integer> PETS = new HashMap<>();

	static
	{
		pet(ItemID.ABYSSALSIRE_PET, "Abyssal Sire");
		pet(ItemID.HYDRAPET, "Alchemical Hydra");
		pet(ItemID.AMOXLIATLPET, "Amoxliatl");
		pet(ItemID.ARAXXORPET, "Araxxor");
		pet(ItemID.CALLISTO_PET, "Callisto", "Artio");
		pet(ItemID.HELL_PET, "Cerberus");
		pet(ItemID.OLMPET, "Chambers of Xeric", "Chambers of Xeric Challenge Mode");
		pet(ItemID.CHAOSELEPET, "Chaos Elemental", "Chaos Fanatic");
		pet(ItemID.SARADOMINPET, "Commander Zilyana");
		pet(ItemID.COREPET, "Corporeal Beast");
		pet(ItemID.PRIMEPET, "Dagannoth Prime", "Dagannoth Kings");
		pet(ItemID.REXPET, "Dagannoth Rex");
		pet(ItemID.SUPREMEPET, "Dagannoth Supreme");
		pet(ItemID.DOMPET, "Doom of Mokhaiotl");
		pet(ItemID.DUKESUCELLUSPET, "Duke Sucellus");
		pet(ItemID.BANDOSPET, "General Graardor");
		pet(ItemID.MOLEPET, "Giant Mole");
		pet(ItemID.DAWNPET, "Grotesque Guardians");
		pet(ItemID.HUEYPET, "Hueycoatl");
		pet(ItemID.KQPET_WALKING, "Kalphite Queen");
		pet(ItemID.KBDPET, "King Black Dragon");
		pet(ItemID.KRAKENPET, "Kraken", "Cave Kraken");
		pet(ItemID.ARMADYLPET, "Kree'arra");
		pet(ItemID.ZAMORAKPET, "K'ril Tsutsaroth");
		pet(ItemID.NEXPET, "Nex");
		pet(ItemID.NIGHTMAREPET, "Nightmare", "The Nightmare of Ashihama", "Phosani's Nightmare");
		pet(ItemID.MUSPAHPET, "Phantom Muspah");
		pet(ItemID.SARACHNISPET, "Sarachnis");
		pet(ItemID.SCORPIA_PET, "Scorpia");
		pet(ItemID.SCURRIUSPET, "Scurrius");
		pet(ItemID.SKOTIZOPET, "Skotizo");
		pet(ItemID.SOLHEREDITPET, "Sol Heredit", "Fortis Colosseum");
		pet(ItemID.VENENATIS_PET, "Venenatis", "Spindel");
		pet(ItemID.TEMPOROSSPET, "Tempoross");
		pet(ItemID.GAUNTLETPET, "Gauntlet", "Corrupted Gauntlet", "Crystalline Hunllef", "Corrupted Hunllef");
		pet(ItemID.LEVIATHANPET, "Leviathan");
		pet(ItemID.RTBRANDAPET, "Royal Titans");
		pet(ItemID.WHISPERERPET, "Whisperer");
		pet(ItemID.VERZIKPET, "Theatre of Blood", "Theatre of Blood Hard Mode");
		pet(ItemID.SMOKEPET, "Thermonuclear Smoke Devil");
		pet(ItemID.WARDENPET_TUMEKEN, "Tombs of Amascut", "Tombs of Amascut Expert Mode");
		pet(ItemID.INFERNOPET, "TzKal-Zuk", "Inferno");
		pet(ItemID.JAD_PET, "TzTok-Jad", "Fight Caves", "TzHaar Fight Cave");
		pet(ItemID.VARDORVISPET, "Vardorvis");
		pet(ItemID.VETION_PET, "Vet'ion", "Calvar'ion");
		pet(ItemID.VORKATHPET, "Vorkath");
		pet(ItemID.PHOENIXPET, "Wintertodt");
		pet(ItemID.YAMAPET, "Yama");
		pet(ItemID.ZALCANOPET, "Zalcano");
		pet(ItemID.SNAKEPET, "Zulrah");
	}

	private BossIcon()
	{
	}

	private static void pet(int item, String... bosses)
	{
		for (String b : bosses)
		{
			PETS.put(key(b), item);
		}
	}

	/** The item to draw for a boss, by the name the website or the hiscores give it; 0 for one with no pet. */
	static int item(String boss)
	{
		return PETS.getOrDefault(key(boss), 0);
	}

	private static String key(String boss)
	{
		return boss.toLowerCase(Locale.ROOT).replaceFirst("^the ", "").replaceAll("[^a-z]", "");
	}
}
