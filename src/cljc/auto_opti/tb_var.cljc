(ns auto-opti.tb-var
  "`tb-var` stores a `value` at a `bucket` in time.

  You can choose among the following variant `tb-var-additive-deltas`, `tb-var-additive-contiguous`, `tb-var-latest-deltas`, `tb-var-latest-contiguous`, `tb-var-latest-appended`, `tb-var-cumulative-deltas`, `tb-var-cumulative-contiguous`, `tb-var-cumulative-appended`, or even build you own as it implements the `opt-tb-protocol`.

  The \"`bucket`\" concept is a natural integer (starting at `0`) representing the time in the internals of the simulation.

  Some `bucket` of a `tb-var` can be grouped in `bucket-aggregate`, note that this `bucket-aggregate` will be seen as the `bucket` of the newly created `tb-var`."
  (:require
   [auto-core.log                                     :as core-log]
   [auto-core.schema                                  :as core-schema]
   [auto-opti                                         :as-alias opti]
   [auto-opti.tb-var.impl.aggregates                  :as opt-tb-aggregates]
   [auto-opti.tb-var.impl.aggregator                  :as opt-tb-aggregator]
   [auto-opti.tb-var.impl.storage-strategy.appended   :as opt-tb-appended]
   [auto-opti.tb-var.impl.storage-strategy.contiguous :as opt-tb-contiguous]
   [auto-opti.tb-var.impl.storage-strategy.deltas     :as opt-tb-deltas]
   [auto-opti.tb-var.impl.var-additive                :as opt-tb-var-additive]
   [auto-opti.tb-var.impl.var-aggregated              :as opt-tb-var-aggregated]
   [auto-opti.tb-var.impl.var-cumulative              :as opt-tb-var-cumulative]
   [auto-opti.tb-var.impl.var-filtered                :as opt-tb-var-filtered]
   [auto-opti.tb-var.impl.var-latest                  :as opt-tb-var-latest]
   [auto-opti.tb-var.protocol                         :as opt-tb-protocol]))

(defn validate-default-value
  "Returns `nil` when `default-value` can be the one of an additive or a cumulative `tb-var`, a number, the errors
  otherwise."
  [default-value]
  (when-let [errors (core-schema/validate-data-humanize 'number? default-value)]
    {:default-value errors}))

(defn- build-numerical
  "The `tb-var` built by `make` with the `storage` and the `default-value`, `nil` and a logged warning when it is refused."
  [make storage default-value]
  (if-let [error (validate-default-value default-value)]
    (do (core-log/warn-data error "tb-var not built, see `auto-opti.tb-var/validate-default-value`")
        nil)
    (make storage default-value)))

(defn tb-var-additive-deltas
  "Creates an `additive` `tb-var` storing the values with `deltas`.

  Data that are additive over buckets:

  * `default-value` is the default value for new or empty buckets, it should be the \"`0`\" of your `+` operator.
  * If a value is set to an empty bucket, the value is replacing the `default-value`.
  * If a value is already stored in that bucket, it will be added to the existing value.
  * The values should be numerical to support +.

  For instance, a production is additive, since a new production recorded in the same scenario-time is added to the previous auto-opti.tb-var.impl.additive.

  This form is optimized for variables that has few values over the horizon, as it is storing only deltas, so only change in the value.

  Returns nil and logs a warning when `default-value` is not a number, see [[validate-default-value]]."
  ([default-value] (build-numerical opt-tb-var-additive/make (opt-tb-deltas/make) default-value))
  ([] (opt-tb-var-additive/make (opt-tb-deltas/make))))

(defn tb-var-additive-contiguous
  "Creates an `additive` `tb-var` storing the values with `contiguous`.

  Data that are additive over buckets:

  * `default-value` is the default value for new or empty buckets, it should be the \"`0`\".
  * If a value is set to an empty bucket, the value is replacing the `default-value`.
  * If a value is already stored in that bucket, it will be added to the existing value.
  * The values should be numerical to support +.

  For instance, a production is additive, since a new production recorded in the same scenario-time is added to the previous auto-opti.tb-var.impl.additive.

  This form is optimized for variables that has values all over the horizon, as it is storing in contiguous data structure.

  Returns nil and logs a warning when `default-value` is not a number, see [[validate-default-value]]."
  ([default-value]
   (build-numerical opt-tb-var-additive/make (opt-tb-contiguous/make) default-value))
  ([] (opt-tb-var-additive/make (opt-tb-contiguous/make))))

(defn tb-var-latest-deltas
  "A `tb-var-latest` is a time-based variable that, when a measure is set at bucket `b`, is setting all further buckets to this value unless another measure is done in between.

  * `default-value` is the default value if no value is set for a bucket nor for previous ones.
  * If a value is set to an empty bucket, the value is replacing the `default-value` for this bucket and all further ones.
  * If a value is stored to the same bucket, the previous value is replaced with that new one.
  * If a value is stored for `b2`, a further bucket in the horizon, the former value stay valid until `b2`.
  * The values can be whatever, as no operation is done on it.

  For instance, a stock level is such, since a new stock level will be recorded at that moment.

  This form particularly is optimized for variables that has few values over the horizon, as it is storing deltas."
  ([] (tb-var-latest-deltas nil))
  ([default-value] (opt-tb-var-latest/make (opt-tb-deltas/make) default-value)))

(defn tb-var-latest-contiguous
  "A `tb-var-latest` is a time-based variable that, when a measure is set at bucket `b`, is setting all further buckets to this value unless another measure is done in between.

  * `default-value` is the default value if no value is set for a bucket nor for previous ones.
  * If a value is set to an empty bucket, the value is replacing the `default-value` for this bucket and all further ones.
  * If a value is stored to the same bucket, the previous value is replaced with that new one.
  * If a value is stored for `b2`, a further bucket in the horizon, the former value stay valid until `b2`.
  * The values can be whatever, as no operation is done on it.

  For instance, a stock level is such, since a new stock level will be recorded at that moment.

  This form particularly is optimized for variables that has values all over the horizon, as it is storing in contiguous data strucure."
  [default-value]
  (opt-tb-var-latest/make (opt-tb-contiguous/make) default-value))

(defn tb-var-latest-appended
  "A `tb-var-latest`, see [[tb-var-latest-deltas]], storing the values with `appended`.

  This form is optimized for measures done in the order of the buckets, as in a simulation, however far the buckets are
  from each other: a measure is added at the end, a bucket is read in logarithmic time. A measure before the last measured
  bucket is slow, in linear time."
  ([] (tb-var-latest-appended nil))
  ([default-value] (opt-tb-var-latest/make (opt-tb-appended/make) default-value)))

(defn tb-var-cumulative-deltas
  "A `tb-var-cumulative` is a running total: a measure of `data` at bucket `b` adds `data` to the value of `b` and of
  every later bucket.

  * `default-value` is the value before any measure, the \"`0`\" of your `+` operator.
  * Several measures at the same bucket add up.
  * The values should be numerical to support +.

  For instance, the number of successes so far in a sequence of trials, measured `1` at each success.

  Measuring in the order of the buckets only adds one total; a measure before the last measured bucket also updates the
  totals after it.

  This form is optimized for variables that has few values over the horizon, as it is storing only the measured buckets.

  Returns nil and logs a warning when `default-value` is not a number, see [[validate-default-value]]."
  ([default-value] (build-numerical opt-tb-var-cumulative/make (opt-tb-deltas/make) default-value))
  ([] (tb-var-cumulative-deltas 0)))

(defn tb-var-cumulative-contiguous
  "A `tb-var-cumulative` is a running total: a measure of `data` at bucket `b` adds `data` to the value of `b` and of
  every later bucket.

  * `default-value` is the value before any measure, the \"`0`\" of your `+` operator.
  * Several measures at the same bucket add up.
  * The values should be numerical to support +.

  For instance, the number of successes so far in a sequence of trials, measured `1` at each success.

  Measuring in the order of the buckets only adds one total; a measure before the last measured bucket also updates the
  totals after it.

  This form is optimized for variables that has values all over the horizon, as it is storing in contiguous data structure:
  a bucket is read at once when it is measured, else after the buckets without measure just before it.

  Returns nil and logs a warning when `default-value` is not a number, see [[validate-default-value]]."
  ([default-value]
   (build-numerical opt-tb-var-cumulative/make (opt-tb-contiguous/make) default-value))
  ([] (tb-var-cumulative-contiguous 0)))

(defn tb-var-cumulative-appended
  "A `tb-var-cumulative`, see [[tb-var-cumulative-deltas]], storing the totals with `appended`.

  This form is optimized for measures done in the order of the buckets, as in a simulation, however far the buckets are
  from each other: a total is added at the end, a bucket is read in logarithmic time. A measure before the last measured
  bucket is slower, as it also updates the totals after it.

  Returns nil and logs a warning when `default-value` is not a number, see [[validate-default-value]]."
  ([default-value]
   (build-numerical opt-tb-var-cumulative/make (opt-tb-appended/make) default-value))
  ([] (tb-var-cumulative-appended 0)))

(defn default
  "Default value before measurement in the `tb-var`."
  [tb-var]
  (opt-tb-protocol/default tb-var))

(defn get-measure
  "Returns the data stored at time `bucket`."
  [tb-var bucket]
  (opt-tb-protocol/get-measure tb-var bucket))

(defn get-measures
  "Returns the range of data in `[bucket-begin;bucket-end[`."
  [tb-var buckets]
  (opt-tb-protocol/get-measures tb-var buckets))

(defn measure
  "Returns a new instance of TimeBased with `data` measured at time `bucket`. The effect will depend on the kind of TimeBased."
  [tb-var bucket data]
  (opt-tb-protocol/measure tb-var bucket data))

(defn aggregator
  "Returns the `aggregator` based on the `aggregates`.

  Returns nil and logs a warning when they are refused, see [[validate-aggregates]]."
  [aggregates]
  (opt-tb-aggregates/make-aggregator aggregates))

(defn validate-aggregates
  "Returns `nil` when the `aggregates` build an `aggregator`, the errors otherwise: a field out of its domain, an
  aggregate without any bucket, or two aggregates sharing buckets."
  [aggregates]
  (opt-tb-aggregates/validate aggregates))

(defn to-bucket-aggregate
  "Translate `bucket` to a `bucket-aggregate` thanks to the `aggregator`."
  [aggregator bucket]
  (opt-tb-aggregator/bucket-aggregate aggregator bucket))

(defn to-bucket
  "Translate bucket-aggregate to `bucket` thanks to the `aggregator`."
  [aggregator bucket-aggregator]
  (opt-tb-aggregator/bucket-range aggregator bucket-aggregator))

(defn to-bucket-aggregates
  "Translate a range of `bucket` to `bucket-aggregates` thanks to the `aggregator`."
  [aggregator buckets]
  (opt-tb-aggregator/bucket-aggregates aggregator buckets))

(defn tb-var-aggregated
  "Creates a `tb-var` using the `aggregator` to store the `values` with aggregateed `bucket`.

  Returns nil and logs a warning when there is no `aggregator`, as when its aggregates are refused, or no `time-based`,
  as when its default value is refused."
  [aggregator time-based]
  (if-let [error (cond
                   (nil? aggregator) :no-aggregator
                   (nil? time-based) :no-tb-var)]
    (do (core-log/warn-data {:error error} "aggregated tb-var not built") nil)
    (opt-tb-var-aggregated/make time-based aggregator)))

(defn validate-period
  "Returns `nil` when `from` and `to` are the bounds of a period `[from;to[`, each one a natural integer or `nil`, not
  empty; the errors otherwise."
  [from to]
  (let [bound [:maybe [:and :int [:>= 0]]]]
    (or (core-schema/validate-data-humanize [:map [:from bound] [:to bound]]
                                            {:from from
                                             :to to})
        (when (and from to (<= to from))
          {:error :empty-period
           :from from
           :to to}))))

(defn tb-var-filtered
  "The `tb-var` seen over the buckets `[from;to[` only, `nil` outside. A `nil` bound limits nothing: `6 nil` ignores a
  warm-up ending at bucket `6`.

  * A level, see [[tb-var-latest-deltas]], keeps at `from` the value measured before it.
  * A running total, see [[tb-var-cumulative-deltas]], starts again at `from`. When it is aggregated, it starts again at
    the beginning of the aggregate where `from` is, whose measures are not told apart.
  * The `tb-var` is not changed: it can be seen over other periods, its measures done outside this one included.

  ```clojure
  (-> (tb-var-latest-appended) (measure 2 67) (measure 5 70) (tb-var-filtered 3 nil) (get-measures (range 7)))
  ;; => [nil nil nil 67 67 70 70]
  ```

  Returns nil and logs a warning when the period is refused, see [[validate-period]], or without `tb-var`."
  [tb-var from to]
  (if-let [error (if (nil? tb-var) {:error :no-tb-var} (validate-period from to))]
    (do (core-log/warn-data error "filtered tb-var not built") nil)
    (opt-tb-var-filtered/make tb-var from to)))

(defn total
  "The sum over the buckets `[from;to[`:

  * of what is measured there, for an additive or a cumulative `tb-var`, e.g. the number of items produced;
  * of the value at each bucket, for a latest value one, whose values are numbers: a level counts as long as it lasts,
    e.g. `3` items in stock during `4` days are `12`. It is its [[mean]] multiplied by its [[duration]], `nil` when it
    has no value there.

  `nil` for an aggregated `tb-var`."
  [tb-var from to]
  (opt-tb-protocol/total tb-var from to))

(defn duration
  "The number of buckets of `[from;to[` where the `tb-var` has a value."
  [tb-var from to]
  (second (opt-tb-protocol/values-sum tb-var from to)))

(defn mean
  "The mean of the values, numbers, at each bucket of `[from;to[`: a level counts as long as it lasts. The buckets
  without value are ignored, `nil` when none has one."
  [tb-var from to]
  (let [[sum nb] (opt-tb-protocol/values-sum tb-var from to)] (when (pos? nb) (double (/ sum nb)))))

(defn stays
  "The stays of the keys in a latest value `tb-var`, see [[tb-var-latest-deltas]], whose values are the collections of the
  keys present, e.g. the entities in a queue: a vector of maps of `:key`, `:from` the bucket from which the key is
  there and `:to` the one from which it is not. `nil` for the other kinds of `tb-var`.

  Only the stays begun and ended in `[from;to[` are returned. A key there twice has two stays, the first one begun is the
  first one ended. A key there and gone at the same bucket has none, as a bucket keeps its last value.

  ```clojure
  (-> (tb-var-latest-appended) (measure 2 [:a]) (measure 3 [:a :b]) (measure 6 [:b]) (stays 0 10))
  ;; => [{:key :a :from 2 :to 6}]
  ```"
  [tb-var from to]
  (opt-tb-protocol/stays tb-var from to))
