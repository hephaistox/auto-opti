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
