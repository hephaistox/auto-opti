(ns auto-opti.tb-var.impl.storage-strategy.contiguous
  "Stores data in a contiguous data structure, a vector with one slot per bucket from `0` to the last one set.

  Setting the bucket following the last one appends to the vector; setting a later one appends also `nil` for the
  buckets skipped. Nothing is allocated in advance: in a persistent vector, appending costs less than replacing a slot."
  {:no-doc true}
  (:require
   [auto-opti.tb-var.impl.storage-strategy :as opt-tb-ss]))

(defn- assoc-slot
  "Sets `v` in the slot `k` of the vector `contiguous`, the slots missing before it are filled with `nil`."
  [contiguous k v]
  (loop [contiguous contiguous]
    (if (< (count contiguous) k) (recur (conj contiguous nil)) (assoc contiguous k v))))

(defrecord ContiguousStrategy [contiguous]
  opt-tb-ss/BucketData
    (assoc-date [_ k v] (ContiguousStrategy. (assoc-slot contiguous k v)))
    (capacity [_] (count contiguous))
    (get-after [_ k]
      (let [size (count contiguous)]
        (loop [i (max k 0)]
          (when (< i size) (let [v (get contiguous i)] (if (some? v) v (recur (inc i))))))))
    (get-before [_ k]
      ;; A loop, not a lazy sequence: a measure read at each bucket of a simulation must cost no allocation.
      (loop [i (min k (dec (count contiguous)))]
        (when (>= i 0) (let [v (get contiguous i)] (if (some? v) v (recur (dec i)))))))
    (get-exact [_ k] (get contiguous k))
    (get-measures [this buckets] (map (fn [k] (opt-tb-ss/get-exact this k)) buckets))
    (nb-set [_] (count (filter some? contiguous)))
    (reduce-range [_ from to f init]
      (let [end (min to (count contiguous))]
        (loop [i (max 0 from)
               acc init]
          (if (< i end)
            (let [v (nth contiguous i)] (recur (inc i) (if (some? v) (f acc i v) acc)))
            acc))))
    (range-dates [this] [(->> (range 0 (count contiguous))
                              (filter (partial opt-tb-ss/get-exact this))
                              first)
                         (->> (range (dec (count contiguous)) -1 -1)
                              (filter (partial opt-tb-ss/get-exact this))
                              first)])
    (update-after [_ k f]
      (let [size (count contiguous)]
        (loop [updated contiguous
               i (max 0 (inc k))]
          (if (< i size)
            (let [v (nth contiguous i)]
              (recur (if (some? v) (assoc updated i (f v)) updated) (inc i)))
            (ContiguousStrategy. updated)))))
    (update-date [_ k f args]
      (ContiguousStrategy. (assoc-slot contiguous k (apply f (get contiguous k) args)))))

(defn make [] (->ContiguousStrategy []))
