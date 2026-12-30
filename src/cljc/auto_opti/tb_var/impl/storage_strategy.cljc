(ns auto-opti.tb-var.impl.storage-strategy
  "Strategies to store data in `tb-var`.

  Note: `get-exact` and `get-measures` are redundant functionaly but are here to optimize performance."
  {:no-doc true})

(defprotocol BucketData
  (assoc-date [this bucket v]
   "Associates value `v` to date `bucket`")
  (capacity [_]
   "Returns the number of slots of the storage, set or not.")
  (get-after [this bucket]
   "Returns the first value after `bucket`")
  (get-before [this bucket]
   "Returns the first value before `bucket`")
  (get-exact [this bucket]
   "Get the value at `bucket`")
  (get-measures [this buckets]
   "A subset of values between `[bucket-start;bucket-end[`.")
  (nb-set [_]
   "Returns the number of data assoced in the datastructure")
  (reduce-range [this from to f init]
   "Reduces with `(f acc bucket value)` the values set in `[from;to[`, in the order of the buckets, `nil` excepted.")
  (range-dates [_]
   "Returns the range of the dataset")
  (update-after [this bucket f]
   "Updates with function `f` each value set strictly after `bucket`, `nil` values excepted.")
  (update-date [this bucket f args]
   "Updates the value at `bucket` with function `f`,  `args` is a collection of supplementary data passed to `f`"))

(defn occupation-rate
  "Calculates the occupation rate of `storage`, the part of its slots that are set, `0` when it is empty."
  [storage]
  (let [capacity (capacity storage)] (if (zero? capacity) 0 (/ (nb-set storage) capacity))))

(defn sum-lasting
  "The sum of the values at each bucket of `[from;to[`, each value lasting until the next one set, and the number of
  buckets with a value. `value-before` is the value at `from` when none is set there, `nil` if there is none. The cost
  depends on the number of values set, not on the length of the period."
  [storage from to value-before]
  (if (< from to)
    (let [add (fn [[sum nb since value] bucket new-value]
                (if (nil? value)
                  [sum nb bucket new-value]
                  (let [duration (- bucket since)]
                    [(+ sum (* value duration)) (+ nb duration) bucket new-value])))
          [sum nb] (add (reduce-range storage from to add [0 0 from value-before]) to nil)]
      [sum nb])
    [0 0]))

(defn- set-present
  "The stays once the keys present are `ks`, from `bucket` on. `present` holds the buckets where the stays of each key
  have begun, the first one first, `nil` when it is before the period."
  [[present stays] bucket ks]
  (let [nb-by-key (frequencies ks)]
    (reduce (fn [[present stays] k]
              (let [begun (get present k [])
                    nb-more (- (get nb-by-key k 0) (count begun))
                    nb-ended (max 0 (- nb-more))
                    still (into (subvec begun nb-ended) (repeat nb-more bucket))]
                [(if (seq still) (assoc present k still) (dissoc present k))
                 (into stays
                       (keep (fn [from]
                               (when from
                                 {:key k
                                  :from from
                                  :to bucket})))
                       (subvec begun 0 nb-ended))]))
            [present stays]
            (distinct (concat (keys present) ks)))))

(defn stays
  "The stays begun and ended in `[from;to[`, the values being the collections of the keys present, each one lasting until
  the next one set. `keys-before` are the keys present just before `from`."
  [storage from to keys-before]
  (let [begun-before (update-vals (frequencies keys-before) #(vec (repeat % nil)))]
    (second (reduce-range storage from to set-present [begun-before []]))))
