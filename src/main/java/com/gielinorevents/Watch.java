package com.gielinorevents;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What the server says about this player's event: the items and kill counts to watch,
 * and the team's board for the side panel.
 */
class Watch
{
	final boolean ok;
	final String error;
	final String eventId;
	final String eventName;
	final String eventKind;
	final String eventStatus;
	final long eventStart;
	final long eventEnd;
	final String teamName;
	final String teamColor;
	final boolean waiting;
	/** The staff wants the event, team, player and time stamped under every screenshot. */
	final boolean stamp;
	/** The server's clock when it answered (0 if unknown). */
	final long serverNow;
	/** Board size (bingo) or sea size (sea battle). */
	final int size;
	final Score score;
	final Shots shots;
	final Set<Integer> items = new HashSet<>();
	final Set<String> sources = new HashSet<>();
	final List<Tile> tiles = new ArrayList<>();
	final Map<Integer, String> itemNames = new HashMap<>();
	final Map<String, String> sourceNames = new HashMap<>();
	private final Map<String, String> sourceByName = new HashMap<>();
	/** Pets that open tiles want, by boss name (lower case): a pet message in the chat says no name. */
	final Map<String, Integer> pets = new HashMap<>();
	private final Map<String, Integer> idByName = new HashMap<>();

	static class Tile
	{
		String id;
		String name;
		String label;
		String kind;
		String mode;
		String diff;
		String desc;
		int pos;
		boolean visible;
		boolean done;
		boolean pending;
		int have;
		Integer need;
		Integer count;
		int points;
		int icon;
		long doneAt;
		final List<Integer> items = new ArrayList<>();
		final List<Integer> got = new ArrayList<>();
		final List<String> sources = new ArrayList<>();
		final List<String> by = new ArrayList<>();
	}

	static class Score
	{
		int points;
		int tiles;
		int total;
		int rank;
		int teams;
	}

	static class Shots
	{
		int left;
		int earned;
		final Map<String, Integer> per = new HashMap<>();
	}

	Watch(JsonObject j)
	{
		ok = bool(j, "ok");
		error = str(j, "error");
		JsonObject ev = obj(j, "event");
		eventId = ev == null ? null : str(ev, "id");
		eventName = ev == null ? null : str(ev, "name");
		eventKind = ev == null ? null : str(ev, "kind");
		eventStatus = ev == null ? null : str(ev, "status");
		eventStart = ev == null ? 0 : num(ev, "start");
		eventEnd = ev == null ? 0 : num(ev, "end");
		stamp = ev != null && bool(ev, "stamp");
		serverNow = num(j, "now");
		JsonObject team = obj(j, "team");
		teamName = team == null ? null : str(team, "name");
		teamColor = team == null ? null : str(team, "color");
		waiting = bool(j, "waiting");
		size = (int) num(j, "size");
		for (JsonElement e : arr(j, "items"))
		{
			items.add(e.getAsInt());
		}
		for (JsonElement e : arr(j, "sources"))
		{
			sources.add(e.getAsString());
		}
		JsonObject names = obj(j, "names");
		if (names != null)
		{
			for (Map.Entry<String, JsonElement> e : names.entrySet())
			{
				JsonArray list = e.getValue().getAsJsonArray();
				if (list.size() > 0)
				{
					sourceNames.put(e.getKey(), list.get(0).getAsString());
				}
				for (JsonElement n : list)
				{
					sourceByName.put(n.getAsString().toLowerCase(Locale.ROOT), e.getKey());
				}
			}
		}
		JsonObject inames = obj(j, "inames");
		if (inames != null)
		{
			for (Map.Entry<String, JsonElement> e : inames.entrySet())
			{
				try
				{
					int id = Integer.parseInt(e.getKey());
					itemNames.put(id, e.getValue().getAsString());
					idByName.put(e.getValue().getAsString().toLowerCase(Locale.ROOT), id);
				}
				catch (NumberFormatException ignored)
				{
					// not an item id
				}
			}
		}
		JsonObject petList = obj(j, "pets");
		if (petList != null)
		{
			for (Map.Entry<String, JsonElement> e : petList.entrySet())
			{
				pets.put(e.getKey().toLowerCase(Locale.ROOT), e.getValue().getAsInt());
			}
		}
		for (JsonElement e : arr(j, "tiles"))
		{
			JsonObject o = e.getAsJsonObject();
			Tile t = new Tile();
			t.id = str(o, "id");
			t.name = str(o, "name");
			t.label = str(o, "label");
			t.kind = str(o, "kind");
			t.mode = str(o, "mode");
			t.diff = str(o, "diff");
			t.desc = str(o, "desc");
			t.pos = (int) num(o, "pos");
			t.visible = !o.has("visible") || bool(o, "visible");
			t.done = bool(o, "done");
			t.pending = bool(o, "pending");
			t.have = (int) num(o, "have");
			t.need = o.has("need") && !o.get("need").isJsonNull() ? o.get("need").getAsInt() : null;
			t.count = o.has("count") && !o.get("count").isJsonNull() ? o.get("count").getAsInt() : null;
			t.points = (int) num(o, "points");
			t.icon = (int) num(o, "icon");
			t.doneAt = num(o, "doneAt");
			for (JsonElement x : arr(o, "items"))
			{
				t.items.add(x.getAsInt());
			}
			for (JsonElement x : arr(o, "got"))
			{
				t.got.add(x.getAsInt());
			}
			for (JsonElement x : arr(o, "sources"))
			{
				t.sources.add(x.getAsString());
			}
			for (JsonElement x : arr(o, "by"))
			{
				t.by.add(x.getAsString());
			}
			tiles.add(t);
		}
		JsonObject sc = obj(j, "score");
		if (sc != null)
		{
			score = new Score();
			score.points = (int) num(sc, "points");
			score.tiles = (int) num(sc, "tiles");
			score.total = (int) num(sc, "total");
			score.rank = (int) num(sc, "rank");
			score.teams = (int) num(sc, "teams");
		}
		else
		{
			score = null;
		}
		JsonObject sh = obj(j, "shots");
		if (sh != null)
		{
			shots = new Shots();
			shots.left = (int) num(sh, "left");
			shots.earned = (int) num(sh, "earned");
			JsonObject per = obj(sh, "per");
			if (per != null)
			{
				for (Map.Entry<String, JsonElement> e : per.entrySet())
				{
					shots.per.put(e.getKey(), e.getValue().getAsInt());
				}
			}
		}
		else
		{
			shots = null;
		}
	}

	/** True while drops for this event can count. */
	boolean live()
	{
		return ok && !waiting && "live".equals(eventStatus);
	}

	/** A bingo board (classic or iceberg), drawn as a grid. */
	boolean isBingo()
	{
		return ("classic".equals(eventKind) || "iceberg".equals(eventKind)) && size > 0 && !tiles.isEmpty();
	}

	boolean isSeaBattle()
	{
		return "zeeslag".equals(eventKind) && !tiles.isEmpty();
	}

	/** The source id for an NPC name or a loot tracker name (raids, chests), or null. */
	String sourceFor(String name)
	{
		return name == null ? null : sourceByName.get(name.toLowerCase(Locale.ROOT));
	}

	/** The item id of a watched item by its name (for the collection log message), or null. */
	Integer itemByName(String name)
	{
		return name == null ? null : idByName.get(name.toLowerCase(Locale.ROOT));
	}

	/** The pet an open tile wants from this boss, or null. */
	Integer petFor(String bossName)
	{
		return bossName == null ? null : pets.get(bossName.toLowerCase(Locale.ROOT));
	}

	/** The source id for a boss name in a chat message ("Nightmare" or "The Nightmare"), or null. */
	String sourceForChat(String name)
	{
		if (name == null)
		{
			return null;
		}
		for (String n : ChatParse.names(name))
		{
			String id = sourceFor(n);
			if (id != null)
			{
				return id;
			}
		}
		return null;
	}

	String itemName(int id)
	{
		String n = itemNames.get(id);
		return n == null ? "Item " + id : n;
	}

	String sourceName(String id)
	{
		String n = sourceNames.get(id);
		return n == null ? id : n;
	}

	Tile tile(String id)
	{
		for (Tile t : tiles)
		{
			if (t.visible && t.id != null && t.id.equals(id))
			{
				return t;
			}
		}
		return null;
	}

	List<Tile> tiles()
	{
		return Collections.unmodifiableList(tiles);
	}

	private static JsonObject obj(JsonObject o, String k)
	{
		return o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : null;
	}

	private static JsonArray arr(JsonObject o, String k)
	{
		return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray();
	}

	private static boolean bool(JsonObject o, String k)
	{
		return o.has(k) && !o.get(k).isJsonNull() && o.get(k).getAsBoolean();
	}

	private static long num(JsonObject o, String k)
	{
		return o.has(k) && !o.get(k).isJsonNull() && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : 0;
	}

	private static String str(JsonObject o, String k)
	{
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
	}
}
