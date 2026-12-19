package com.gielinorevents;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Talks to the sites in {@link Server}: the plugin functions, and the chat lines (a database function). */
@Singleton
public class GielinorEventsApi
{
	private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

	/** A failure. retry: worth trying again later (no connection, the server busy), not a real "no". */
	interface Fail
	{
		void accept(String message, boolean retry);
	}

	@Inject
	private OkHttpClient http;

	@Inject
	private Gson gson;

	/** watchlist, drop, kills. */
	void function(Server server, JsonObject body, Consumer<JsonObject> ok, Fail fail)
	{
		post(server, server.baseUrl + server.functionPath, body, ok, fail);
	}

	/** The chat lines of other players: a database function, so polling costs no function calls. */
	void chat(Server server, String code, String rsn, long since, Consumer<JsonObject> ok, Consumer<String> fail)
	{
		JsonObject body = new JsonObject();
		body.addProperty("p_code", code);
		body.addProperty("p_rsn", rsn);
		body.addProperty("p_since", since);
		post(server, server.baseUrl + server.chatPath, body, ok, (m, r) -> fail.accept(m));
	}

	private void post(Server server, String url, JsonObject body, Consumer<JsonObject> ok, Fail fail)
	{
		Request request = new Request.Builder()
			.url(url)
			.header("apikey", server.key)
			.header("Content-Type", "application/json")
			.post(RequestBody.create(JSON, gson.toJson(body)))
			.build();
		http.newCall(request).enqueue(new Callback()
		{
			@Override
			public void onFailure(Call call, IOException e)
			{
				fail.accept("No connection with " + server.title + ".", true);
			}

			@Override
			public void onResponse(Call call, Response response)
			{
				try (ResponseBody b = response.body())
				{
					String text = b == null ? "" : b.string();
					if (!response.isSuccessful())
					{
						int c = response.code();
						fail.accept(server.title + " answered with an error (" + c + ").", c == 429 || c >= 500);
						return;
					}
					JsonObject j = gson.fromJson(text, JsonObject.class);
					if (j == null)
					{
						fail.accept("Empty answer from " + server.title + ".", true);
						return;
					}
					ok.accept(j);
				}
				catch (Exception e)
				{
					fail.accept("Could not read the answer of " + server.title + ".", true);
				}
			}
		});
	}
}
