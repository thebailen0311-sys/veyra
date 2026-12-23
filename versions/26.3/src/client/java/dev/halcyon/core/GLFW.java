package dev.halcyon.core;

/** Key numbers as older versions used them. Everything of ours, configs included, speaks these; the game now has its own. */
public final class GLFW {
	public static final int GLFW_KEY_ESCAPE = 256, GLFW_KEY_BACKSPACE = 259, GLFW_KEY_ENTER = 257, GLFW_KEY_TAB = 258, GLFW_KEY_RIGHT = 262, GLFW_KEY_LEFT = 263, GLFW_KEY_DOWN = 264, GLFW_KEY_UP = 265, GLFW_KEY_DELETE = 261, GLFW_KEY_RIGHT_SHIFT = 344, GLFW_PRESS = 1;
	private static final int[] PAIRS = {32, 44, 39, 52, 44, 54, 45, 45, 46, 55, 47, 56, 48, 39, 49, 30, 50, 31, 51, 32, 52, 33, 53, 34, 54, 35, 55, 36, 56, 37, 57, 38, 59, 51, 61, 46, 65, 4, 66, 5, 67, 6, 68, 7, 69, 8, 70, 9, 71, 10, 72, 11, 73, 12, 74, 13, 75, 14, 76, 15, 77, 16, 78, 17, 79, 18, 80, 19, 81, 20, 82, 21, 83, 22, 84, 23, 85, 24, 86, 25, 87, 26, 88, 27, 89, 28, 90, 29, 91, 47, 92, 49, 93, 48, 96, 53, 256, 41, 257, 40, 258, 43, 259, 42, 260, 73, 261, 76, 262, 79, 263, 80, 264, 81, 265, 82, 266, 75, 267, 78, 268, 74, 269, 77, 280, 57, 281, 71, 282, 83, 283, 70, 284, 72, 290, 58, 291, 59, 292, 60, 293, 61, 294, 62, 295, 63, 296, 64, 297, 65, 298, 66, 299, 67, 300, 68, 301, 69, 302, 104, 303, 105, 304, 106, 305, 107, 306, 108, 307, 109, 308, 110, 309, 111, 310, 112, 311, 113, 312, 114, 313, 115, 320, 98, 321, 89, 322, 90, 323, 91, 324, 92, 325, 93, 326, 94, 327, 95, 328, 96, 329, 97, 332, 85, 334, 87, 335, 88, 340, 225, 341, 224, 342, 226, 343, 227, 344, 229, 345, 228, 346, 230, 347, 231};

	private GLFW() {
	}

	public static int fromGame(int code) {
		for (int i = 0; i < PAIRS.length; i += 2) if (PAIRS[i + 1] == code) return PAIRS[i];
		return -1;
	}

	public static int toGame(int key) {
		for (int i = 0; i < PAIRS.length; i += 2) if (PAIRS[i] == key) return PAIRS[i + 1];
		return 0;
	}

	/** Left, right, middle and on from zero; the game counts left, middle, right from one. */
	public static int button(int game) {
		return game == 1 ? 0 : game == 2 ? 2 : game == 3 ? 1 : game - 1;
	}
}
