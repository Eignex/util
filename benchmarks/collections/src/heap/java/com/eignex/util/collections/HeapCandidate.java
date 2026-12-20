package com.eignex.util.collections;

/**
 * JVM-only experiment. Sharing the Kotlin file's package lets us use its actual storage
 * classes without exposing them in the library. Each JMH fork sees one concrete heap.
 */
public abstract class HeapCandidate {
    public abstract int extractMax();
    public abstract void restore(int id);
    public abstract void bump(int id, double delta);
    public abstract void scale(double factor);
    public abstract double keyOf(int id);
    public abstract int peekMax();

    public enum Variant {
        stock, binary, four, eight, increase, add;

        public HeapCandidate create(int size, boolean paged) {
            if (this == stock) {
                IndexedMaxHeap heap = paged ? IndexedMaxHeap.Companion.fullWithZeroKeys(size)
                                            : new IndexedMaxHeap(size);
                if (!paged) for (int i = 0; i < size; i++) heap.insert(i, 0);
                return new HeapCandidate() {
                    public int extractMax() { return heap.extractMax(); }
                    public void restore(int id) { heap.restore(id); }
                    public void bump(int id, double delta) { heap.updateKey(id, heap.keyOf(id) + delta); }
                    public void scale(double factor) { heap.scaleKeys(factor); }
                    public double keyOf(int id) { return heap.keyOf(id); }
                    public int peekMax() { return heap.peekMax(); }
                };
            }
            return switch (this) {
                case four -> new Model(size, paged) { int shift() { return 2; } };
                case eight -> new Model(size, paged) { int shift() { return 3; } };
                case increase -> new Model(size, paged) {
                    public void bump(int id, double delta) { increaseKey(id, keyOf(id) + delta); }
                };
                case add -> new Model(size, paged) {
                    public void bump(int id, double delta) { addToKey(id, delta); }
                };
                default -> new Model(size, paged);
            };
        }
    }

    /** Equal keys use identity order. For varying keys try Floyd's bottom-up heap construction. */
    public static HeapCandidate bulk(int size, double[] priorities) {
        Model heap = new Model(size, false);
        if (priorities != null) {
            for (int i = 0; i < size; i++) {
                if (Double.isNaN(priorities[i])) throw new IllegalArgumentException();
                heap.keys.set(i, priorities[i]);
            }
            for (int i = size / 2 - 1; i >= 0; i--) heap.siftDown(i);
        }
        return heap;
    }

    private static class Model extends HeapCandidate {
        final HeapIndices heap, pos;
        final HeapKeys keys;
        int size;

        Model(int size, boolean paged) {
            this.size = size;
            heap = new HeapIndices(size, paged, 0);
            pos = new HeapIndices(size, paged, -1);
            keys = new HeapKeys(size, paged);
            if (!paged) {
                heap.reset();
                pos.reset();
            }
        }

        int shift() { return 1; }
        public double keyOf(int id) { return keys.get(id); }
        public int peekMax() { return size == 0 ? -1 : heap.get(0); }
        public void scale(double factor) { keys.scale(factor); }
        public void bump(int id, double delta) { updateKey(id, keyOf(id) + delta); }

        void updateKey(int id, double value) {
            if (Double.isNaN(value)) throw new IllegalArgumentException();
            double old = keys.get(id);
            keys.set(id, value);
            int p = pos.get(id);
            if (p < 0) return;
            if (value > old) siftUp(p);
            else if (value < old) siftDown(p);
        }

        void increaseKey(int id, double value) {
            if (!(value >= keys.get(id))) throw new IllegalArgumentException();
            setIncreased(id, value);
        }

        void addToKey(int id, double delta) {
            double value = keys.get(id) + delta;
            if (!(delta >= 0) || Double.isNaN(value)) throw new IllegalArgumentException();
            setIncreased(id, value);
        }

        void setIncreased(int id, double value) {
            keys.set(id, value);
            int p = pos.get(id);
            if (p >= 0) siftUp(p);
        }

        public void restore(int id) {
            if (pos.get(id) >= 0) return;
            put(size, id);
            siftUp(size++);
        }

        public int extractMax() {
            if (size == 0) return -1;
            int id = heap.get(0);
            pos.set(id, -1);
            if (--size > 0) {
                put(0, heap.get(size));
                siftDown(0);
            }
            return id;
        }

        private void put(int p, int id) {
            heap.set(p, id);
            pos.set(id, p);
        }

        private void siftUp(int p) {
            int id = heap.get(p);
            double key = keys.get(id);
            while (p > 0) {
                int parent = (p - 1) >>> shift();
                int parentId = heap.get(parent);
                if (keys.get(parentId) >= key) break;
                put(p, parentId);
                p = parent;
            }
            put(p, id);
        }

        private void siftDown(int p) {
            int id = heap.get(p);
            double key = keys.get(id);
            int arity = 1 << shift();
            while (size > 1 && p <= ((size - 2) >>> shift())) {
                int first = (p << shift()) + 1;
                int count = Math.min(arity, size - first);
                int pick = first;
                double best = keys.get(heap.get(first));
                for (int j = 1; j < count; j++) {
                    double next = keys.get(heap.get(first + j));
                    if (next > best) {
                        best = next;
                        pick = first + j;
                    }
                }
                if (best <= key) break;
                put(p, heap.get(pick));
                p = pick;
            }
            put(p, id);
        }
    }
}
