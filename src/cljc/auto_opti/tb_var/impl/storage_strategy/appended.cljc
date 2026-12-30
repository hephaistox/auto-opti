(ns auto-opti.tb-var.impl.storage-strategy.appended
  "Stores data in two vectors of the same size, the buckets set, in increasing order, and their values.

  Made for buckets set in their order, as a simulation does: setting the last bucket or a later one only touches the end
  of the vectors, whatever the buckets skipped. A bucket is read by a binary search. Setting a bucket before the last one
  is possible but slow, in linear time, as the vectors are built again when it is inserted."
  {:no-doc true}
  (:require
   [auto-opti.tb-var.impl.storage-strategy :as opt-tb-ss]))

(defn- index-before
  "The index in the sorted vector `buckets` of `k`, or of the last bucket before it, `-1` if there is none."
  [buckets k]
  (let [last-index (dec (count buckets))]
    (if (and (>= last-index 0) (<= (nth buckets last-index) k))
      last-index
      (loop [low 0
             high last-index]
        (if (<= low high)
          (let [middle (quot (+ low high) 2)]
            (if (<= (nth buckets middle) k) (recur (inc middle) high) (recur low (dec middle))))
          high)))))

(defn- insert-at
  "The vector `v` with `x` inserted at the index `i`."
  [v i x]
  (-> (into [] (subvec v 0 i))
      (conj x)
      (into (subvec v i))))

(defrecord AppendedStrategy [buckets values]
  opt-tb-ss/BucketData
    (assoc-date [_ k v]
      (let [i (index-before buckets k)]
        (cond
          (and (>= i 0) (= k (nth buckets i))) (AppendedStrategy. buckets (assoc values i v))
          (= (inc i) (count buckets)) (AppendedStrategy. (conj buckets k) (conj values v))
          :else (AppendedStrategy. (insert-at buckets (inc i) k) (insert-at values (inc i) v)))))
    (capacity [_] (count buckets))
    (get-after [_ k]
      (let [i (index-before buckets k)]
        (if (and (>= i 0) (= k (nth buckets i))) (nth values i) (get values (inc i)))))
    (get-before [_ k] (get values (index-before buckets k)))
    (get-exact [_ k]
      (let [i (index-before buckets k)] (when (and (>= i 0) (= k (nth buckets i))) (nth values i))))
    (get-measures [this ks] (mapv (fn [k] (opt-tb-ss/get-exact this k)) ks))
    (nb-set [_] (count buckets))
    (reduce-range [_ from to f init]
      (let [size (count buckets)]
        (loop [i (inc (index-before buckets (dec from)))
               acc init]
          (if (and (< i size) (< (nth buckets i) to))
            (let [v (nth values i)] (recur (inc i) (if (some? v) (f acc (nth buckets i) v) acc)))
            acc))))
    (range-dates [_] [(first buckets) (peek buckets)])
    (update-after [_ k f]
      (let [size (count buckets)]
        (loop [updated values
               i (inc (index-before buckets k))]
          (if (< i size)
            (let [v (nth values i)] (recur (if (some? v) (assoc updated i (f v)) updated) (inc i)))
            (AppendedStrategy. buckets updated)))))
    (update-date [this k f args]
      (opt-tb-ss/assoc-date this k (apply f (opt-tb-ss/get-exact this k) args))))

(defn make [] (->AppendedStrategy [] []))
