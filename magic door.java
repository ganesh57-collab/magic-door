import java.io.BufferedInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public class Main {

    static class FastScanner {
        private final BufferedInputStream in = new BufferedInputStream(System.in);
        private final byte[] buffer = new byte[1 << 12];
        private int ptr = 0, len = 0;

        private int readByte() throws IOException {
            if (ptr >= len) {
                len = in.read(buffer);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buffer[ptr++];
        }

        int nextInt() throws IOException {
            int c;
            while ((c = readByte()) != -1 && c <= ' ') ;
            if (c == -1) return Integer.MIN_VALUE;
            int sign = 1;
            if (c == '-') {
                sign = -1;
                c = readByte();
            }
            int res = 0;
            while (c > ' ') {
                res = res * 10 + (c - '0');
                c = readByte();
            }
            return res * sign;
        }
    }

    static class Door {
        int u, v, cost, reqKey;
        Door(int u, int v, int cost, int reqKey) {
            this.u = u;
            this.v = v;
            this.cost = cost;
            this.reqKey = reqKey;
        }
    }

    static class State implements Comparable<State> {
        int room;
        int keysMask;     // Keys currently held (1 bit per key 0..K-1)
        int unlockedMask; // Doors permanently unlocked (1 bit per door 0..M-1)
        int disabledMask; // Doors permanently disabled (1 bit per door 0..M-1)
        int energyUsed;

        State(int room, int keysMask, int unlockedMask, int disabledMask, int energyUsed) {
            this.room = room;
            this.keysMask = keysMask;
            this.unlockedMask = unlockedMask;
            this.disabledMask = disabledMask;
            this.energyUsed = energyUsed;
        }

        @Override
        public int compareTo(State other) {
            return Integer.compare(this.energyUsed, other.energyUsed);
        }
    }

    // Encode (room, keysMask, unlockedMask, disabledMask) into a compact long key
    static long encodeState(int room, int keysMask, int unlockedMask, int disabledMask) {
        long res = room;
        res = (res << 8) | (keysMask & 0xFFL);
        res = (res << 20) | (unlockedMask & 0xFFFFFL);
        res = (res << 20) | (disabledMask & 0xFFFFFL);
        return res;
    }

    public static void main(String[] args) throws IOException {
        FastScanner fs = new FastScanner();

        int N = fs.nextInt();
        if (N == Integer.MIN_VALUE) return;
        int M = fs.nextInt();
        int S = fs.nextInt();
        int D = fs.nextInt();
        int E = fs.nextInt();
        int K = fs.nextInt();
        int P = fs.nextInt();

        Door[] doors = new Door[M];
        List<List<Integer>> roomDoors = new ArrayList<>();
        for (int i = 0; i <= N; i++) {
            roomDoors.add(new ArrayList<>());
        }

        int initialUnlockedMask = 0;
        for (int i = 0; i < M; i++) {
            int u = fs.nextInt();
            int v = fs.nextInt();
            int c = fs.nextInt();
            int r = fs.nextInt();
            doors[i] = new Door(u, v, c, r);
            roomDoors.get(u).add(i);
            roomDoors.get(v).add(i);
            if (r == 0) {
                initialUnlockedMask |= (1 << i);
            }
        }

        // Keys located in each room (0-indexed key bits)
        int[] roomKeys = new int[N + 1];
        for (int i = 0; i < K; i++) {
            int keyRoom = fs.nextInt();
            roomKeys[keyRoom] |= (1 << i);
        }

        // Switches located in each room: union of unlock masks and disable masks
        int[] roomSwitchUnlock = new int[N + 1];
        int[] roomSwitchDisable = new int[N + 1];
        for (int i = 0; i < P; i++) {
            int swRoom = fs.nextInt();
            int L = fs.nextInt();
            for (int j = 0; j < L; j++) {
                int doorIdx = fs.nextInt() - 1;
                roomSwitchUnlock[swRoom] |= (1 << doorIdx);
            }
            int B = fs.nextInt();
            for (int j = 0; j < B; j++) {
                int doorIdx = fs.nextInt() - 1;
                roomSwitchDisable[swRoom] |= (1 << doorIdx);
            }
        }

        if (S == D) {
            System.out.println(0);
            return;
        }

        // Entering room S at start picks up keys and activates switches in S
        int startKeys = roomKeys[S];
        int startUnlocked = initialUnlockedMask | roomSwitchUnlock[S];
        int startDisabled = roomSwitchDisable[S];

        // Note: Entering a room with a key/switch a second time has no new effect because:
        // - Keys in room R were already picked up on the first visit (and cannot be re-picked even after consumption).
        // - Switches in room R already turned on forever on the first visit.
        // We track visitedRoomsMask (or rely on state encoding) so keys in a room are never duplicated!
        // Since N <= 100, we include a visitedRooms bitset in our state so keys in room X are only collected once.

        PriorityQueue<FullState> pq = new PriorityQueue<>();
        Map<FullKey, Integer> bestEnergy = new HashMap<>();

        long visLo = 0L, visHi = 0L;
        if (S <= 63) visLo |= (1L << S);
        else visHi |= (1L << (S - 64));

        FullKey startKey = new FullKey(S, startKeys, startUnlocked, startDisabled, visLo, visHi);
        bestEnergy.put(startKey, 0);
        pq.add(new FullState(startKey, 0));

        while (!pq.isEmpty()) {
            FullState cur = pq.poll();
            FullKey ck = cur.key;

            Integer recorded = bestEnergy.get(ck);
            if (recorded != null && cur.energy > recorded) {
                continue;
            }

            if (ck.room == D) {
                System.out.println(cur.energy);
                return;
            }

            for (int dIdx : roomDoors.get(ck.room)) {
                // 1. Door must not be disabled
                if ((ck.disabled & (1 << dIdx)) != 0) continue;

                Door d = doors[dIdx];
                // 2. Energy after paying cost C must be <= E
                int nextEnergy = cur.energy + d.cost;
                if (nextEnergy > E) continue;

                // 3. Door must be unlocked OR traveler must hold matching key R (1-indexed)
                int nextKeys = ck.keys;
                int nextUnlocked = ck.unlocked;
                if ((ck.unlocked & (1 << dIdx)) == 0) {
                    int keyBit = d.reqKey - 1;
                    if ((ck.keys & (1 << keyBit)) == 0) {
                        continue;
                    }
                    // Consume key and permanently unlock this door
                    nextKeys &= ~(1 << keyBit);
                    nextUnlocked |= (1 << dIdx);
                }

                int nextRoom = (d.u == ck.room) ? d.v : d.u;

                // If nextRoom == D, journey ends immediately (keys/switches in D have no effect)
                if (nextRoom == D) {
                    System.out.println(nextEnergy);
                    return;
                }

                long nVisLo = ck.visLo;
                long nVisHi = ck.visHi;
                int nextDisabled = ck.disabled;

                boolean alreadyVisited = (nextRoom <= 63)
                        ? ((nVisLo & (1L << nextRoom)) != 0)
                        : ((nVisHi & (1L << (nextRoom - 64))) != 0);

                if (!alreadyVisited) {
                    if (nextRoom <= 63) nVisLo |= (1L << nextRoom);
                    else nVisHi |= (1L << (nextRoom - 64));

                    nextKeys |= roomKeys[nextRoom];
                    nextUnlocked |= roomSwitchUnlock[nextRoom];
                    nextDisabled |= roomSwitchDisable[nextRoom];
                }

                FullKey nk = new FullKey(nextRoom, nextKeys, nextUnlocked, nextDisabled, nVisLo, nVisHi);
                Integer prevBest = bestEnergy.get(nk);
                if (prevBest == null || nextEnergy < prevBest) {
                    bestEnergy.put(nk, nextEnergy);
                    pq.add(new FullState(nk, nextEnergy));
                }
            }
        }

        System.out.println(-1);
    }

    static final class FullKey {
        final int room;
        final int keys;
        final int unlocked;
        final int disabled;
        final long visLo;
        final long visHi;

        FullKey(int room, int keys, int unlocked, int disabled, long visLo, long visHi) {
            this.room = room;
            this.keys = keys;
            this.unlocked = unlocked;
            this.disabled = disabled;
            this.visLo = visLo;
            this.visHi = visHi;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof FullKey)) return false;
            FullKey k = (FullKey) o;
            return room == k.room && keys == k.keys && unlocked == k.unlocked
                    && disabled == k.disabled && visLo == k.visLo && visHi == k.visHi;
        }

        @Override
        public int hashCode() {
            int h = room;
            h = 31 * h + keys;
            h = 31 * h + unlocked;
            h = 31 * h + disabled;
            h = 31 * h + Long.hashCode(visLo);
            h = 31 * h + Long.hashCode(visHi);
            return h;
        }
    }

    static final class FullState implements Comparable<FullState> {
        final FullKey key;
        final int energy;

        FullState(FullKey key, int energy) {
            this.key = key;
            this.energy = energy;
        }

        @Override
        public int compareTo(FullState o) {
            return Integer.compare(this.energy, o.energy);
        }
    }
}
