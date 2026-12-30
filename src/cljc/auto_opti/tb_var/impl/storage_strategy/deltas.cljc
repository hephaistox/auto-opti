(ns auto-opti.tb-var.impl.storage-strategy.deltas
  "Stores data in a collection of time / data pair fashion."
  {:no-doc true}
  (:require
   [auto-core.data.map                     :as utils-map]
   [auto-opti.tb-var.impl.storage-strategy :as opt-tb-ss]))

(defrecord DeltaStrategy [deltas]
  opt-tb-ss/BucketData
    (assoc-date [_ k v] (DeltaStrategy. (assoc deltas k v)))
    (capacity [_] (count deltas))
    (get-after [this k]
      (let [k-after (utils-map/get-key-or-after deltas k)] (opt-tb-ss/get-exact this k-after)))
    (get-before [this k]
      (let [k-before (utils-map/get-key-or-before deltas k)] (opt-tb-ss/get-exact this k-before)))
    (get-exact [_ k] (get deltas k))
    (get-measures [this buckets] (mapv (fn [k] (opt-tb-ss/get-exact this k)) buckets))
    (nb-set [_] (count deltas))
    (reduce-range [_ from to f init]
      (reduce (fn [acc [k v]] (if (some? v) (f acc k v) acc)) init (subseq deltas >= from < to)))
    (range-dates [_] (let [v (keys deltas)] [(apply min v) (apply max v)]))
    (update-after [_ k f]
      (DeltaStrategy. (reduce (fn [updated [k-after v]]
                                (if (some? v) (assoc updated k-after (f v)) updated))
                              deltas
                              (subseq deltas > k))))
    (update-date [_ k f args] (DeltaStrategy. (apply update deltas k f args))))

(defn make [] (->DeltaStrategy (sorted-map)))
