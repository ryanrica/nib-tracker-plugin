package com.nibtracker;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.Test;

public class HubRulesTest
{
	private static final String HUB = "Plugin Hub review: https://github.com/runelite/plugin-hub#reviewing (\"If it is difficult for us to ensure the plugin isn't against the rules we will not merge it\").";
	private static final String JAGEX = "Jagex's third-party client guidelines: https://secure.runescape.com/m=news/third-party-client-guidelines?oldschool=1";
	private static final String REJECTED = "RuneLite's rejected features: https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features";

	private static final Object[][] BANNED = {
		{"java\\.lang\\.reflect|\\.setAccessible\\(|Class\\.forName\\(|\\.getDeclared(Field|Method|Constructor)s?\\(", "Reflection is forbidden on the Plugin Hub. Use the RuneLite API (client, gamevals in net.runelite.api.gameval) or ask on the RuneLite Discord for an API.", HUB},
		{"com\\.sun\\.jna|\\bnative\\s+[\\w<>\\[\\]]+\\s+\\w+\\s*\\(|System\\.load(Library)?\\(", "JNI and JNA are forbidden on the Plugin Hub. Do it in Java with the RuneLite API.", HUB},
		{"sun\\.misc\\.Unsafe|jdk\\.internal|org\\.lwjgl", "Direct native memory access (Unsafe, LWJGL) is forbidden on the Plugin Hub.", HUB},
		{"ProcessBuilder|Runtime\\.getRuntime\\(\\)\\.exec|\\bProcess\\s+\\w+\\s*=", "Running external processes is forbidden on the Plugin Hub. Open a page with LinkBrowser; do the work in Java.", HUB},
		{"ClassLoader|defineClass|javax\\.tools|javax\\.script|MethodHandles\\.Lookup", "Loading or generating code at runtime is forbidden on the Plugin Hub. Ship everything in the jar.", HUB},
		{"ObjectInputStream|ObjectOutputStream|implements\\s+[\\w\\s,]*Serializable", "Java serialization is forbidden on the Plugin Hub. Use the injected Gson for JSON.", HUB},
		{"Thread\\.sleep\\(", "Never Thread.sleep: it freezes the client or a pool thread. Schedule with the ScheduledExecutorService (and cancel the future in shutDown), or act on the next GameTick.", HUB},
		{"\\.awaitTermination\\(", "Never block in startUp or shutDown: call shutdownNow() and cancel the scheduled futures instead of awaitTermination.", HUB},
		{"HttpURLConnection|java\\.net\\.http|org\\.apache\\.http", "Use the injected OkHttpClient (@Inject OkHttpClient) with enqueue(), never another HTTP client, and only through NibTrackerApi.", HUB},
		{"new\\s+Gson\\s*\\(|new\\s+GsonBuilder\\s*\\(", "Use the injected Gson (@Inject Gson), or gson.newBuilder() to derive one, never a new Gson.", HUB},
		{"java\\.awt\\.Desktop", "Open links with LinkBrowser.browse, not java.awt.Desktop.", HUB},
		{"JFileChooser", "Pick files with RuneLite's Filepath.Chooser, not JFileChooser.", HUB},
		{"java\\.awt\\.Robot|new\\s+(KeyEvent|MouseEvent|MouseWheelEvent)\\s*\\(|\\.dispatchEvent\\(", "No injecting input events: the plugin must never press keys or click for the player.", JAGEX},
		{"VarClientStr\\.CHATBOX_TYPED_TEXT|ChatboxInput|setVarcStrValue\\(", "No autotyping: the plugin must not put text into the chatbox input.", REJECTED},
		{"\\.(?:setHidden|setClickMask|setOriginalWidth|setOriginalHeight)\\(", "Changing widgets' hidden state or click zones is restricted (no unhiding hidden components, no resizing click zones). Ask Ryca before adding one, with the rule it keeps to.", JAGEX},
		{"\\blog\\.info\\(", "Use log.debug: RuneLite runs at INFO in production, so info logs fill players' log files.", HUB},
	};

	private static final Pattern URL = Pattern.compile("https?://[^\"'\\s)]+");
	private static final Pattern ALLOWED_URL = Pattern.compile("^(https://nibtracker\\.com|https://oldschool\\.runescape\\.wiki/w/)");

	private static List<Path> sources() throws IOException
	{
		try (Stream<Path> s = Files.walk(Paths.get("src/main/java")))
		{
			return s.filter(p -> p.toString().endsWith(".java")).sorted().collect(Collectors.toList());
		}
	}

	private static String code(Path p) throws IOException
	{
		String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
		return s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
	}

	@Test
	public void noForbiddenApis() throws IOException
	{
		List<String> bad = new ArrayList<>();
		for (Path p : sources())
		{
			String[] lines = code(p).split("\n");
			for (Object[] rule : BANNED)
			{
				Pattern re = Pattern.compile((String) rule[0]);
				for (int i = 0; i < lines.length; i++)
				{
					if (re.matcher(lines[i]).find())
					{
						bad.add(p + ":" + (i + 1) + "  " + lines[i].trim() + "\n    " + rule[1] + "\n    " + rule[2]);
					}
				}
			}
		}
		if (!bad.isEmpty())
		{
			fail("The plugin must pass the Plugin Hub's review or it can't exist (an outside rule: ask Ryca before any exception).\n" + String.join("\n", bad));
		}
	}

	@Test
	public void itemNamesAreThePlainOnes() throws IOException
	{
		List<String> bad = new ArrayList<>();
		for (Path p : sources())
		{
			Matcher m = Pattern.compile("getItemComposition\\([^;]*?\\)\\s*\\.getName\\(\\)").matcher(code(p));
			while (m.find())
			{
				bad.add(p + ": " + m.group());
			}
		}
		assertTrue("Use getMembersName(): on a free world getName() ends members' items in \" (Members)\", and the website and goals then don't know them: " + bad, bad.isEmpty());
	}

	@Test
	public void talksOnlyToNibTracker() throws IOException
	{
		List<String> bad = new ArrayList<>();
		for (Path p : sources())
		{
			String src = code(p);
			Matcher m = URL.matcher(src);
			while (m.find())
			{
				if (!ALLOWED_URL.matcher(m.group()).find())
				{
					bad.add(p + ": " + m.group());
				}
			}
			if (!p.getFileName().toString().equals("NibTrackerApi.java") && src.contains("newCall("))
			{
				bad.add(p + ": makes its own HTTP call");
			}
		}
		assertTrue("Every request goes to https://nibtracker.com through NibTrackerApi, after the player opts in (syncEnabled), so the one IP warning covers it. "
			+ "A wiki link is fine only as a page the player opens with LinkBrowser. Other hosts: " + bad + "\n" + HUB, bad.isEmpty());
	}

	@Test
	public void syncIsOptInWithTheIpWarning() throws IOException
	{
		String cfg = new String(Files.readAllBytes(Paths.get("src/main/java/com/nibtracker/NibTrackerConfig.java")), StandardCharsets.UTF_8);
		String how = "A toggle that sends anything to a third-party server must be off by default and carry RuneLite's warning text word for word. " + HUB;
		assertTrue(how, cfg.contains("String WARNING = \"This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers\";"));
		for (String key : new String[]{"syncEnabled", "siteSends"})
		{
			Matcher m = Pattern.compile("keyName = \"" + key + "\",[^)]*?warning = WARNING[^)]*?\\)\\s*default boolean " + key + "\\(\\)\\s*\\{\\s*return false;").matcher(cfg);
			assertTrue(key + ": " + how, m.find());
		}
	}
}
