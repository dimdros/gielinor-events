package com.gielinorevents;

public enum ChatMode
{
	EVERYONE("Everyone in the event"),
	MY_TEAM("My team only"),
	MINE("Only my own drops"),
	OFF("Off");

	private final String name;

	ChatMode(String name)
	{
		this.name = name;
	}

	@Override
	public String toString()
	{
		return name;
	}
}
