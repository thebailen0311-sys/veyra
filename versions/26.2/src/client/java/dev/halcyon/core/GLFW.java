package dev.halcyon.core;

/** Key numbers. This version of the game still speaks the same ones we do. */
public final class GLFW {
	public static final int GLFW_KEY_ESCAPE = 256, GLFW_KEY_BACKSPACE = 259, GLFW_KEY_DELETE = 261, GLFW_KEY_RIGHT_SHIFT = 344, GLFW_PRESS = 1;

	private GLFW() {
	}

	public static int fromGame(int code) {
		return code;
	}

	public static int toGame(int key) {
		return key;
	}

	public static int button(int game) {
		return game;
	}
}
