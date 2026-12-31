package lockdown;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

final class LiftBoard {
    enum Line {
        POWER("Питание", "Вызов заблокирован", 0),
        BRAKE("Тормоз", "Ожидание +30 с", 600),
        DOORS("Двери", "Открытие +10 с", 200);

        final String label, effect;
        final int delay;

        Line(String label, String effect, int delay) {
            this.label = label;
            this.effect = effect;
            this.delay = delay;
        }

        String effect(RoundRules rules) {
            return switch (this) {
                case POWER -> effect;
                case BRAKE -> "Ожидание +" + delay * rules.pace() / 20 + " с";
                case DOORS -> "Открытие +" + delay * rules.pace() / 20 + " с";
            };
        }
    }

    static final int WIDTH = 7, HEIGHT = 7, REPAIR_ROWS = 3, SIZE = WIDTH * HEIGHT;
    static final int UP = 1, RIGHT = 2, DOWN = 4, LEFT = 8, WIRE = 15;
    static final int PROTECTED = 16, CONNECTED = 32;
    static final int START = 3 * WIDTH, END = START + WIDTH - 1;
    static final int[] STEP = {-WIDTH, 1, WIDTH, -1};

    private static int rotate(int mask) {
        return (mask << 1 & WIRE) | (mask >> 3 & 1);
    }

    private static int neighbor(int index, int direction, int size) {
        int next = index + STEP[direction];
        if (next < 0 || next >= size || direction == 1 && index % WIDTH == WIDTH - 1
                || direction == 3 && index % WIDTH == 0) return -1;
        return next;
    }

    private static void connect(int[] cells, int from, int to) {
        for (int d = 0; d < 4; d++) {
            if (neighbor(from, d, cells.length) != to) continue;
            cells[from] |= 1 << d;
            cells[to] |= 1 << ((d + 2) % 4);
            return;
        }
        throw new IllegalArgumentException("Invalid circuit edge");
    }

    private static int[] trace(int height, int deviation) {
        var random = ThreadLocalRandom.current();
        int[] cells = new int[WIDTH * height];
        int row = height / 2;
        int from = random.nextInt(1, WIDTH - 2);
        int to = random.nextInt(from + 1, WIDTH - 1);
        int offset = random.nextBoolean() ? deviation : -deviation;
        int current = row * WIDTH;
        for (int x = 0; x < WIDTH; x++) {
            int targetRow = row + (x >= from && x < to ? offset : 0);
            while (current / WIDTH != targetRow) {
                int next = current + Integer.signum(targetRow - current / WIDTH) * WIDTH;
                connect(cells, current, next);
                current = next;
            }
            if (x + 1 < WIDTH) {
                connect(cells, current, current + 1);
                current++;
            }
        }
        return cells;
    }

    static int distance(int[] cells, int start, int end) {
        int[] distances = new int[cells.length];
        Arrays.fill(distances, -1);
        var queue = new ArrayDeque<Integer>();
        queue.add(start);
        distances[start] = 0;
        while (!queue.isEmpty()) {
            int cell = queue.removeFirst();
            if (cell == end) return distances[cell];
            for (int d = 0; d < 4; d++) {
                int next = neighbor(cell, d, cells.length);
                if (next < 0 || distances[next] >= 0 || (cells[next] & PROTECTED) != 0
                        || (cells[cell] & 1 << d) == 0 || (cells[next] & 1 << ((d + 2) % 4)) == 0) continue;
                distances[next] = distances[cell] + 1;
                queue.addLast(next);
            }
        }
        return -1;
    }

    static final class Repair {
        private final int[][] wires = new int[Line.values().length][];
        private int connected;
        private int damaged = -1;

        Repair() {
            for (var line : Line.values()) generate(line.ordinal());
        }

        private void generate(int line) {
            int[] solution = trace(REPAIR_ROWS, 1);
            solution[WIDTH] |= LEFT;
            solution[2 * WIDTH - 1] |= RIGHT;
            int[] shuffled = solution.clone();
            var random = ThreadLocalRandom.current();
            for (int i = 0; i < shuffled.length; i++) {
                for (int n = random.nextInt(4); n > 0; n--) shuffled[i] = rotate(shuffled[i]);
            }
            if (solved(shuffled)) shuffled[WIDTH] = rotate(shuffled[WIDTH]);
            int[] verified = shuffled.clone();
            for (int i = 0; i < verified.length; i++) {
                for (int n = 0; n < 4 && verified[i] != solution[i]; n++) verified[i] = rotate(verified[i]);
                if (verified[i] != solution[i]) throw new IllegalStateException("Invalid wire rotation");
            }
            if (!solved(verified)) throw new IllegalStateException("Unreachable lift circuit");
            wires[line] = shuffled;
        }

        private static boolean solved(int[] cells) {
            return (cells[WIDTH] & LEFT) != 0 && (cells[2 * WIDTH - 1] & RIGHT) != 0
                    && distance(cells, WIDTH, 2 * WIDTH - 1) >= 0;
        }

        boolean turn(int index) {
            int length = WIDTH * REPAIR_ROWS;
            if (index < 0 || index >= length * wires.length) return false;
            int line = index / length;
            int cell = index % length;
            if ((connected & 1 << line) != 0 || wires[line][cell] == 0) return false;
            wires[line][cell] = rotate(wires[line][cell]);
            if (solved(wires[line])) {
                connected |= 1 << line;
                if (damaged == line) damaged = -1;
            }
            return true;
        }

        void damage(Line line) {
            damaged = line.ordinal();
            connected &= ~(1 << damaged);
            generate(damaged);
        }

        int connected() { return connected; }
        int damaged() { return damaged; }
        boolean complete() { return connected == (1 << wires.length) - 1; }

        int[] snapshot() {
            int[] result = new int[WIDTH * REPAIR_ROWS * wires.length];
            for (int i = 0; i < wires.length; i++) {
                System.arraycopy(wires[i], 0, result, i * wires[i].length, wires[i].length);
            }
            return result;
        }
    }

    static final class Sabotage {
        final Line line;
        private final int[] cells;
        private final List<Integer> path = new ArrayList<>();
        int alarm;

        Sabotage(Line line) {
            this.line = line;
            cells = trace(HEIGHT, line.ordinal() + 1);
            var random = ThreadLocalRandom.current();
            var leaves = new ArrayList<Integer>();
            for (int i = 0; i < 13; i++) {
                var edges = new ArrayList<int[]>();
                for (int cell = 0; cell < cells.length; cell++) {
                    if (cells[cell] == 0 || cell == END) continue;
                    for (int d = 0; d < 4; d++) {
                        int next = neighbor(cell, d, cells.length);
                        if (next >= 0 && cells[next] == 0) edges.add(new int[]{cell, next});
                    }
                }
                if (edges.isEmpty()) break;
                var edge = edges.get(random.nextInt(edges.size()));
                connect(cells, edge[0], edge[1]);
                leaves.remove(Integer.valueOf(edge[0]));
                leaves.add(edge[1]);
            }
            Collections.shuffle(leaves, random);
            for (int i = 0; i < Math.min(4, leaves.size()); i++) cells[leaves.get(i)] |= PROTECTED;
            int steps = distance(cells, START, END);
            if (steps != 6 + 2 * (line.ordinal() + 1) || steps * 12 + 40 >= DeviceGame.DURATION) {
                throw new IllegalStateException("Unreachable sabotage contact");
            }
            path.add(START);
        }

        boolean click(int index) {
            if (index < 0 || index >= cells.length || alarm > 0) return false;
            if ((cells[index] & PROTECTED) != 0) {
                path.clear();
                path.add(START);
                alarm = 25;
                return false;
            }
            int previous = path.indexOf(index);
            if (previous >= 0) {
                path.subList(previous + 1, path.size()).clear();
                return false;
            }
            int last = path.get(path.size() - 1);
            for (int d = 0; d < 4; d++) {
                if (neighbor(last, d, cells.length) != index || (cells[last] & 1 << d) == 0) continue;
                path.add(index);
                return index == END;
            }
            return false;
        }

        int[] snapshot() {
            int[] result = cells.clone();
            for (int index : path) result[index] |= CONNECTED;
            return result;
        }
    }

    private LiftBoard() {}
}
