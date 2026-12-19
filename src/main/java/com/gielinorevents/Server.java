package com.gielinorevents;

/**
 * The two sites the plugin can talk to. The shape of the code decides which: Gielinor Events makes codes like
 * MISK-7Q4F (one dash), the Misklikkers site makes codes like MK-7Q4F-B9 (two dashes), a shape Gielinor Events
 * never makes. Both keys are public: the websites show them too.
 */
enum Server
{
	GIELINOR_EVENTS("Gielinor Events", "https://hehsbytcxwrbjgydvjjv.supabase.co", "sb_publishable_u0sR_bQdHbvWGh5UzIa0pA_CslwlQLS",
		"/functions/v1/ge", "/rest/v1/rpc/ge_chat"),
	MISKLIKKERS("Misklikkers", "https://obamizcdihsoezzivohg.supabase.co", "sb_publishable_Vu9ACe0DigBl8BsxXz8H2w_EKkGvyD5",
		"/functions/v1/mk-plugin", "/rest/v1/rpc/mk_plugin_chat");

	final String title;
	final String baseUrl;
	final String key;
	final String functionPath;
	final String chatPath;

	Server(String title, String baseUrl, String key, String functionPath, String chatPath)
	{
		this.title = title;
		this.baseUrl = baseUrl;
		this.key = key;
		this.functionPath = functionPath;
		this.chatPath = chatPath;
	}

	static Server forCode(String code)
	{
		return code != null && code.matches("MK-[A-Z0-9]{4}-[A-Z0-9]{2}") ? MISKLIKKERS : GIELINOR_EVENTS;
	}
}
