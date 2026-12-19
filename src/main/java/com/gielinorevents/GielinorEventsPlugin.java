package com.gielinorevents;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Provides;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.NpcLootReceived;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.ItemStack;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.loottracker.LootReceived;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.Filepath;
import net.runelite.client.util.Text;
import net.runelite.http.api.loottracker.LootRecordType;

/**
 * Gielinor Events: during a clan event, a drop or kill that is on your team's board goes to the website
 * with a screenshot, and the tile is ticked off. Everything else stays on your computer.
 *
 * One or more event codes at once. A code of the Misklikkers site
 * (MK-XXXX-XX) goes to that site instead. Messages that cannot be sent wait in a queue and are tried again.
 */
@PluginDescriptor(
	name = "Gielinor Events",
	internalName = "gielinor-events",
	description = "Sends drops for your clan event's board to Gielinor Events, with a screenshot",
	tags = {"bingo", "clan", "event", "drops", "tracker"}
)
public class GielinorEventsPlugin extends Plugin
{
	private static final int MAX_SHOT_WIDTH = 1280;
	private static final int MAX_CODES = 5;
	/** A kill count message this long before or after the loot is the same kill. */
	private static final long SAME_KILL_MS = 15_000;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ConfigManager configManager;

	@Inject
	private GielinorEventsConfig config;

	@Inject
	private ItemManager itemManager;

	@Inject
	private DrawManager drawManager;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private Notifier notifier;

	@Inject
	private ScheduledExecutorService executor;

	@Inject
	private Gson gson;

	@Inject
	private GielinorEventsApi api;

	/** One event code in the plugin, with its watchlist. */
	static final class Conn
	{
		final String code;
		final Server server;
		volatile Watch watch;
		volatile String status = "Connecting…";
		volatile boolean connecting;
		volatile long chatSince;

		Conn(String code)
		{
			this.code = code;
			this.server = Server.forCode(code);
		}

		boolean live()
		{
			return watch != null && watch.live();
		}

		String label()
		{
			String site = server == Server.MISKLIKKERS ? "Misklikkers: " : "";
			if (watch != null && watch.eventName != null)
			{
				return site + watch.eventName + " (" + code + ")";
			}
			return site + code;
		}
	}

	private GielinorEventsPanel panel;
	private NavigationButton navButton;
	private final List<ScheduledFuture<?>> tasks = new ArrayList<>();
	private final Map<String, Conn> conns = new ConcurrentHashMap<>();
	private volatile List<String> order = new ArrayList<>();
	private volatile String selected;
	private Outbox outbox;
	private final AtomicBoolean flushing = new AtomicBoolean();

	// Read on the client thread, used on other threads.
	private volatile String rsn;
	private volatile String accountHash;
	// server clock minus this computer's clock, so a stamped time does not depend on the player's clock
	private volatile long clockOffset;
	private volatile String loginStatus = "Type the event code and click Connect.";
	/** The last boss or chest that gave loot (any, not only watched ones): a pet message says no name. */
	private volatile String lastSource;
	private volatile long lastSourceAt;
	/** When a kill count message last came for code|source, so the loot of that kill is not counted again. */
	private final Map<String, Long> chatKills = new ConcurrentHashMap<>();
	/** Items sent from the loot recently: the collection log message of the same drop is not sent again. */
	private final Map<Integer, Long> recentLoot = new ConcurrentHashMap<>();

	@Provides
	GielinorEventsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(GielinorEventsConfig.class);
	}

	@Override
	protected void startUp()
	{
		// the queue goes in the plugin's own folder (.runelite/plugin-data/gielinor-events); without one it stays in memory
		Filepath dir = null;
		try
		{
			dir = getPluginDirectory();
		}
		catch (IOException | IllegalArgumentException e)
		{
			// no folder: the queue works in memory
		}
		outbox = new Outbox(dir, gson);
		panel = new GielinorEventsPanel(this, itemManager);
		navButton = NavigationButton.builder()
			.tooltip("Gielinor Events")
			.icon(GielinorEventsPanel.icon())
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		tasks.add(executor.scheduleWithFixedDelay(this::refresh, 300, 300, TimeUnit.SECONDS));
		tasks.add(executor.scheduleWithFixedDelay(this::pollChat, 20, 20, TimeUnit.SECONDS));
		tasks.add(executor.scheduleWithFixedDelay(this::flush, 15, 15, TimeUnit.SECONDS));
		syncCodes();
		clientThread.invokeLater(this::readPlayer);
		updatePanel();
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(navButton);
		if (panel != null)
		{
			panel.stop();
		}
		for (ScheduledFuture<?> t : tasks)
		{
			t.cancel(true);
		}
		tasks.clear();
		conns.clear();
		rsn = null;
	}

	/* ---------- who is playing ---------- */

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGIN_SCREEN)
		{
			rsn = null;
			for (Conn c : conns.values())
			{
				c.watch = null;
				c.status = "Log in to the game.";
			}
			loginStatus = "Log in to the game.";
			updatePanel();
		}
	}

	@Subscribe
	public void onGameTick(GameTick t)
	{
		if (rsn == null)
		{
			readPlayer();
		}
	}

	private void readPlayer()
	{
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			return;
		}
		Player p = client.getLocalPlayer();
		if (p == null || p.getName() == null)
		{
			return;
		}
		rsn = p.getName();
		accountHash = Long.toString(client.getAccountHash());
		connectAll();
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (GielinorEventsConfig.GROUP.equals(e.getGroup()) && "eventCode".equals(e.getKey()))
		{
			syncCodes();
			connectAll();
		}
	}

	/** The codes in the settings: up to 5, separated by commas or spaces, in capitals. */
	static List<String> parseCodes(String text)
	{
		Set<String> out = new LinkedHashSet<>();
		if (text != null)
		{
			for (String part : text.toUpperCase(Locale.ROOT).split("[\\s,;]+"))
			{
				String c = part.replaceAll("[^A-Z0-9-]", "");
				if (!c.isEmpty() && out.size() < MAX_CODES)
				{
					out.add(c);
				}
			}
		}
		return new ArrayList<>(out);
	}

	String codesText()
	{
		return String.join(", ", order);
	}

	/** From the side panel. */
	void setCodes(String text)
	{
		configManager.setConfiguration(GielinorEventsConfig.GROUP, "eventCode", String.join(", ", parseCodes(text)));
	}

	/** From the side panel: which code's event to show. */
	void select(String code)
	{
		selected = code;
		updatePanel();
	}

	private void syncCodes()
	{
		List<String> codes = parseCodes(config.eventCode());
		conns.keySet().removeIf(c -> !codes.contains(c));
		for (String c : codes)
		{
			conns.computeIfAbsent(c, Conn::new);
		}
		order = codes;
		if (selected == null || !codes.contains(selected))
		{
			selected = codes.isEmpty() ? null : codes.get(0);
		}
		loginStatus = codes.isEmpty() ? "Type the event code and click Connect." : rsn == null ? "Log in to the game to connect." : loginStatus;
		updatePanel();
	}

	/* ---------- connecting: the watchlist ---------- */

	void connectAll()
	{
		syncCodes();
		for (Conn c : conns.values())
		{
			connect(c);
		}
	}

	private void connect(Conn c)
	{
		if (rsn == null)
		{
			c.status = "Log in to the game to connect.";
			updatePanel();
			return;
		}
		if (c.connecting)
		{
			return;
		}
		c.connecting = true;
		c.status = "Connecting…";
		updatePanel();
		api.function(c.server, body("watchlist", c), j -> {
			c.connecting = false;
			Watch w = new Watch(j);
			setWatch(c, w);
			c.chatSince = now();
			c.status = describe(w);
			updatePanel();
			message(w.ok ? "Connected to " + w.eventName + " for " + w.teamName + ". " + (w.live() ? "Drops on your board are sent by themselves." : "The event has not started yet.")
				: (w.error == null ? "Could not connect." : w.error));
		}, (err, retry) -> {
			c.connecting = false;
			c.status = err;
			updatePanel();
		});
	}

	private void refresh()
	{
		if (rsn == null)
		{
			return;
		}
		for (Conn c : conns.values())
		{
			if (c.watch == null || c.connecting)
			{
				continue;
			}
			api.function(c.server, body("watchlist", c), j -> {
				setWatch(c, new Watch(j));
				c.status = describe(c.watch);
				updatePanel();
			}, (err, retry) -> { /* try again next time */ });
		}
	}

	private static String describe(Watch w)
	{
		if (!w.ok)
		{
			return w.error == null ? "Not connected." : w.error;
		}
		if (w.waiting)
		{
			return "Connected. " + w.eventName + " has not started yet.";
		}
		return "Connected. Watching " + w.items.size() + " items" + (w.sources.isEmpty() ? "" : " and " + w.sources.size() + " kill counts") + ".";
	}

	/* ---------- loot and kills ---------- */

	@Subscribe
	public void onNpcLootReceived(NpcLootReceived e)
	{
		NPC npc = e.getNpc();
		handleLoot(npc == null ? null : npc.getName(), e.getItems());
	}

	@Subscribe
	public void onLootReceived(LootReceived e)
	{
		// NPC loot also comes in as NpcLootReceived; take raids, chests and other events from the loot tracker.
		if (e.getType() == LootRecordType.EVENT)
		{
			handleLoot(e.getName(), e.getItems());
		}
	}

	private void handleLoot(String sourceName, Collection<ItemStack> items)
	{
		if (sourceName != null)
		{
			lastSource = sourceName;
			lastSourceAt = System.currentTimeMillis();
		}
		if (rsn == null)
		{
			return;
		}
		Map<Conn, List<int[]>> drops = new LinkedHashMap<>();
		for (Conn c : conns.values())
		{
			Watch w = c.watch;
			if (w == null || !w.live())
			{
				continue;
			}
			List<int[]> hits = new ArrayList<>();
			for (ItemStack it : items)
			{
				int id = itemManager.canonicalize(it.getId());
				if (w.items.contains(id))
				{
					hits.add(new int[]{id, it.getQuantity()});
					recentLoot.put(id, System.currentTimeMillis());
				}
			}
			if (!hits.isEmpty())
			{
				drops.put(c, hits);
			}
			String source = w.sourceFor(sourceName);
			if (source != null && w.sources.contains(source))
			{
				lootKill(c, source);
			}
		}
		if (!drops.isEmpty())
		{
			sendDrops(drops, sourceName, "loot", null);
		}
	}

	/**
	 * A kill seen in the loot. Most bosses also say their kill count in the chat; that message counts the kill.
	 * The loot only counts it when no such message comes (a few seconds before or after).
	 */
	private void lootKill(Conn c, String source)
	{
		String key = c.code + "|" + source;
		long at = System.currentTimeMillis();
		Long chat = chatKills.get(key);
		if (chat != null && at - chat < SAME_KILL_MS)
		{
			return;
		}
		executor.schedule(() -> {
			Long later = chatKills.get(key);
			if (later == null || later < at - SAME_KILL_MS)
			{
				sendKill(c, source);
			}
		}, 4, TimeUnit.SECONDS);
	}

	@Subscribe
	public void onChatMessage(ChatMessage e)
	{
		if (e.getType() != ChatMessageType.GAMEMESSAGE && e.getType() != ChatMessageType.SPAM)
		{
			return;
		}
		if (rsn == null)
		{
			return;
		}
		String msg = Text.removeTags(e.getMessage());
		String boss = ChatParse.killCount(msg);
		if (boss != null)
		{
			for (Conn c : conns.values())
			{
				Watch w = c.watch;
				String source = w == null || !w.live() ? null : w.sourceForChat(boss);
				if (source != null && w.sources.contains(source))
				{
					chatKills.put(c.code + "|" + source, System.currentTimeMillis());
					sendKill(c, source);
				}
			}
			return;
		}
		String item = ChatParse.collectionLog(msg);
		if (item != null)
		{
			collectionLog(item, msg);
			return;
		}
		if (ChatParse.pet(msg))
		{
			// the loot of the kill that gave the pet may come a moment later: wait, then take the last boss
			executor.schedule(() -> pet(msg), 2, TimeUnit.SECONDS);
		}
	}

	private void collectionLog(String item, String msg)
	{
		Map<Conn, List<int[]>> drops = new LinkedHashMap<>();
		for (Conn c : conns.values())
		{
			Watch w = c.watch;
			Integer id = w == null || !w.live() ? null : w.itemByName(item);
			if (id == null || !w.items.contains(id))
			{
				continue;
			}
			Long loot = recentLoot.get(id);
			if (loot != null && System.currentTimeMillis() - loot < 60_000)
			{
				continue;   // the loot of this drop was sent already
			}
			List<int[]> one = new ArrayList<>();
			one.add(new int[]{id, 1});
			drops.put(c, one);
		}
		if (!drops.isEmpty())
		{
			sendDrops(drops, recentSource(), "clog", msg);
		}
	}

	private void pet(String msg)
	{
		String boss = recentSource();
		Map<Conn, List<int[]>> drops = new LinkedHashMap<>();
		for (Conn c : conns.values())
		{
			Watch w = c.watch;
			Integer id = w == null || !w.live() ? null : w.petFor(boss);
			if (id != null && w.items.contains(id))
			{
				List<int[]> one = new ArrayList<>();
				one.add(new int[]{id, 1});
				drops.put(c, one);
			}
		}
		if (!drops.isEmpty())
		{
			sendDrops(drops, boss, "pet", msg);
		}
		else if (boss == null && conns.values().stream().anyMatch(Conn::live))
		{
			log("A pet message, but no boss before it: send the pet by hand on the website.");
		}
	}

	/** The last boss or chest of the past 2 minutes, or null. */
	private String recentSource()
	{
		return lastSource != null && System.currentTimeMillis() - lastSourceAt < 120_000 ? lastSource : null;
	}

	/** One screenshot for every event the drop counts in. */
	private void sendDrops(Map<Conn, List<int[]>> drops, String sourceName, String kind, String msg)
	{
		final String who = rsn, hash = accountHash;
		final long t = now();
		drawManager.requestNextFrameListener(image -> executor.submit(() -> {
			for (Map.Entry<Conn, List<int[]>> e : drops.entrySet())
			{
				Conn c = e.getKey();
				Watch w = c.watch;
				JsonObject b = new JsonObject();
				b.addProperty("a", "drop");
				b.addProperty("code", c.code);
				b.addProperty("rsn", who);
				b.addProperty("hash", hash);
				b.addProperty("cid", UUID.randomUUID().toString());
				b.addProperty("t", t);
				b.addProperty("kind", kind);
				if (msg != null)
				{
					b.addProperty("msg", msg);
				}
				String source = w == null ? null : w.sourceFor(sourceName);
				if (source != null)
				{
					b.addProperty("source", source);
				}
				JsonArray arr = new JsonArray();
				for (int[] h : e.getValue())
				{
					JsonObject o = new JsonObject();
					o.addProperty("id", h[0]);
					o.addProperty("qty", h[1]);
					arr.add(o);
				}
				b.add("items", arr);
				String shot = jpeg(image, stampFor(w, who, t));
				if (shot != null)
				{
					b.addProperty("shot", shot);
				}
				send(c, b, "The drop");
			}
		}));
	}

	private void sendKill(Conn c, String source)
	{
		JsonObject b = body("kills", c);
		b.addProperty("hash", accountHash);
		b.addProperty("source", source);
		b.addProperty("n", 1);
		b.addProperty("cid", UUID.randomUUID().toString());
		b.addProperty("t", now());
		send(c, b, null);
	}

	/** Sends a drop or kill; if the server cannot be reached, it waits in the queue. */
	private void send(Conn c, JsonObject b, String what)
	{
		api.function(c.server, b, r -> onResult(c, r), (err, retry) -> {
			if (retry)
			{
				outbox.add(c.server, c.code, b, System.currentTimeMillis());
				log("No connection: " + (what == null ? "a kill" : what.toLowerCase(Locale.ROOT)) + " waits in the queue and goes as soon as there is one.");
				updatePanel();
			}
			else if (what != null)
			{
				message(what + " could not be sent: " + err);
			}
		});
	}

	/** The queue: one message at a time, the oldest that is due. */
	private void flush()
	{
		long now = System.currentTimeMillis();
		for (Outbox.Item gone : outbox.expired(now))
		{
			log("A message from " + new SimpleDateFormat("HH:mm").format(new Date(gone.first)) + " could not be sent within 6 hours. Send that drop by hand on the website.");
		}
		Outbox.Item it = outbox.due(now);
		if (it == null || !flushing.compareAndSet(false, true))
		{
			return;
		}
		api.function(Outbox.serverOf(it), it.body, r -> {
			outbox.done(it);
			flushing.set(false);
			log("Sent from the queue" + (r.has("again") && r.get("again").getAsBoolean() ? " (it had arrived already)." : "."));
			onResult(conns.get(it.code), r);
		}, (err, retry) -> {
			if (retry)
			{
				outbox.failed(it, System.currentTimeMillis());
			}
			else
			{
				outbox.done(it);
				log("A queued message was refused: " + err);
			}
			flushing.set(false);
			updatePanel();
		});
	}

	int queued()
	{
		return outbox == null ? 0 : outbox.size();
	}

	private void onResult(Conn c, JsonObject r)
	{
		boolean ok = r.has("ok") && r.get("ok").getAsBoolean();
		boolean again = r.has("again") && r.get("again").getAsBoolean();
		if (c != null && r.has("watch") && r.get("watch").isJsonObject())
		{
			setWatch(c, new Watch(r.getAsJsonObject("watch")));
			c.status = describe(c.watch);
		}
		if (ok && r.has("results") && !again)
		{
			for (JsonElement e : r.getAsJsonArray("results"))
			{
				JsonObject x = e.getAsJsonObject();
				String tile = x.get("tile").getAsString();
				String label = x.has("label") && !x.get("label").isJsonNull() && !x.get("label").getAsString().isEmpty() ? " (" + x.get("label").getAsString() + ")" : "";
				boolean done = x.has("done") && x.get("done").getAsBoolean();
				boolean pending = x.has("status") && "pending".equals(x.get("status").getAsString());
				String need = x.has("need") && !x.get("need").isJsonNull() ? x.get("have").getAsInt() + " of " + x.get("need").getAsInt() : "";
				log(tile + label + ": " + (pending ? "waiting for review" : done ? "ticked off" : need));
				if (config.chatMode() != ChatMode.OFF && (pending || done))
				{
					message(tile + label + (pending ? ": sent, waiting for review." : ": ticked off!"));
				}
				if (config.notifyDrops() && (pending || done))
				{
					notifier.notify("Gielinor Events: " + tile + label + (pending ? " sent for review." : " ticked off!"));
				}
			}
		}
		else if (!ok && r.has("checks"))
		{
			for (JsonElement e : r.getAsJsonArray("checks"))
			{
				JsonObject ch = e.getAsJsonObject();
				if (!ch.get("pass").getAsBoolean())
				{
					log("Not counted: " + ch.get("note").getAsString());
					break;
				}
			}
		}
		updatePanel();
	}

	/* ---------- chat messages of other players ---------- */

	private void pollChat()
	{
		ChatMode mode = config.chatMode();
		if (rsn == null || mode == ChatMode.OFF || mode == ChatMode.MINE)
		{
			return;
		}
		for (Conn c : conns.values())
		{
			if (!c.live())
			{
				continue;
			}
			api.chat(c.server, c.code, rsn, c.chatSince, j -> {
				if (!j.has("lines"))
				{
					return;
				}
				for (JsonElement e : j.getAsJsonArray("lines"))
				{
					JsonObject l = e.getAsJsonObject();
					c.chatSince = Math.max(c.chatSince, l.get("at").getAsLong());
					boolean own = l.has("own") && l.get("own").getAsBoolean();
					if (mode == ChatMode.MY_TEAM && !own)
					{
						continue;
					}
					message(l.get("text").getAsString());
				}
			}, err -> { /* next time */ });
		}
	}

	/* ---------- helpers ---------- */

	private JsonObject body(String action, Conn c)
	{
		JsonObject b = new JsonObject();
		b.addProperty("a", action);
		b.addProperty("code", c.code);
		b.addProperty("rsn", rsn);
		return b;
	}

	private void log(String text)
	{
		if (panel != null)
		{
			panel.log(text);
		}
	}

	private void message(String text)
	{
		String msg = new ChatMessageBuilder()
			.append(ChatColorType.HIGHLIGHT)
			.append("[Gielinor Events] ")
			.append(ChatColorType.NORMAL)
			.append(text)
			.build();
		clientThread.invokeLater(() -> chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(msg)
			.build()));
	}

	private void updatePanel()
	{
		if (panel == null)
		{
			return;
		}
		List<GielinorEventsPanel.View> views = new ArrayList<>();
		for (String code : order)
		{
			Conn c = conns.get(code);
			if (c != null)
			{
				views.add(new GielinorEventsPanel.View(c.code, c.label(), rsn == null ? loginStatus : c.status, c.watch));
			}
		}
		String sel = selected, codes = codesText(), none = loginStatus;
		int q = queued();
		SwingUtilities.invokeLater(() -> panel.update(codes, views, sel, none, q));
	}

	/** The server's time, as far as this computer can tell. */
	long now()
	{
		return System.currentTimeMillis() + clockOffset;
	}

	private void setWatch(Conn c, Watch w)
	{
		if (w.serverNow > 0)
		{
			clockOffset = w.serverNow - System.currentTimeMillis();
		}
		c.watch = w;
	}

	private static final Color STRIP = new Color(0x1d, 0x1a, 0x14), STRIP_TEXT = new Color(0xe9, 0xdc, 0xbc);
	private static final DateTimeFormatter STAMP_TIME = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm:ss z", Locale.ENGLISH);

	/** Left and right text of the strip under the screenshot, or null when the event does not want it. */
	static String[] stampFor(Watch w, String who, long at)
	{
		if (w == null || !w.stamp)
		{
			return null;
		}
		String left = (w.eventName == null ? "Gielinor Events" : w.eventName) + "  \u00b7  " + (w.teamName == null ? "No team" : w.teamName) + "  \u00b7  " + (who == null ? "" : who);
		String right = STAMP_TIME.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
		return new String[]{left, right};
	}

	/** The screenshot as JPEG in base64, at most 1280 pixels wide, with the stamp strip under it if asked. */
	static String jpeg(Image image, String[] stamp)
	{
		try
		{
			int w = image.getWidth(null), h = image.getHeight(null);
			if (w <= 0 || h <= 0)
			{
				return null;
			}
			double scale = Math.min(1.0, (double) MAX_SHOT_WIDTH / w);
			int sw = (int) Math.round(w * scale), sh = (int) Math.round(h * scale);
			int strip = stamp == null ? 0 : Math.max(22, Math.round(sw / 48f));
			BufferedImage out = new BufferedImage(sw, sh + strip, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = out.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			g.setColor(Color.BLACK);
			g.fillRect(0, 0, sw, sh);
			g.drawImage(image, 0, 0, sw, sh, null);
			if (stamp != null)
			{
				// a strip under the game, so nothing of the drop is covered
				g.setColor(STRIP);
				g.fillRect(0, sh, sw, strip);
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.round(strip * 0.6f)));
				g.setColor(STRIP_TEXT);
				FontMetrics fm = g.getFontMetrics();
				int y = sh + (strip - fm.getHeight()) / 2 + fm.getAscent(), pad = Math.round(strip * 0.4f);
				int rw = fm.stringWidth(stamp[1]);
				String left = stamp[0];
				for (int n = left.length(); n > 4 && pad + fm.stringWidth(left) > sw - rw - pad * 3; n--)
				{
					left = stamp[0].substring(0, n - 1) + "\u2026";
				}
				g.drawString(left, pad, y);
				g.drawString(stamp[1], sw - pad - rw, y);
			}
			g.dispose();
			Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
			if (!writers.hasNext())
			{
				return null;
			}
			ImageWriter writer = writers.next();
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			try (ImageOutputStream ios = ImageIO.createImageOutputStream(bytes))
			{
				writer.setOutput(ios);
				ImageWriteParam param = writer.getDefaultWriteParam();
				param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
				param.setCompressionQuality(0.8f);
				writer.write(null, new IIOImage(out, null, null), param);
			}
			finally
			{
				writer.dispose();
			}
			return Base64.getEncoder().encodeToString(bytes.toByteArray());
		}
		catch (Exception e)
		{
			return null;
		}
	}
}
