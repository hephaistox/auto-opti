# Time Based

Time based variables (so called `tb-var`) are storing informations relative to time. It is useful in many different situations. You may want to store the best value found so far during an optimization, the stock level during a simulation, the number of produced items, ... There is a variety of situations and expected behaviors and `tb-var` not only aim to store and manipulate them but it offers also a good starting point for reporting and all kind of rendering.

## Quick start

The example below models data like stock entry:
```clojure
(require '[auto-opti.tb-var :as opti-tb])

(-> (opti-tb/tb-var-additive-deltas)
    (opti-tb/measure 3 7)
    (opti-tb/measure 1 4)
    (opti-tb/measure 1 10)
    (opti-tb/get-measures [0 1 2]))
;; => [0 14 0]
```

In the example above, three measures are added. Note that:

- two values are added at bucket `1`, the returned value is the sum of them: `14`
- buckets were no data has been added returns `0`.
- the `tb-var-additive-deltas` is typically useful for production, when each measure correspond to a new group of items produced.

The next example is useful for a stock level. When a data is added in a bucket, it is the value for all following buckets, unless a new value is inserted in between.
```clojure
(require '[auto-opti.tb-var :as opti-tb])

(-> (opti-tb/tb-var-latest-deltas 0)
    (opti-tb/measure 5 7)
    (opti-tb/measure 1 4)
    (opti-tb/measure 1 10)
    (opti-tb/get-measures [0 1 4 40]))
;; => [0 10 10 7]
```

In the example above, four measures are added. Note that:

- measure are not added in a chronological order, however the `4` added at bucket `1` is not replacing the already added value at bucket `5`
- when two values are added at the same bucket (like `1`), only the last measure is kept (`10` in the example)
- `get-measure` applied to buckets before the first measure are returning the default value: `0`,
- bucket `4` returns the measure done at bucket `1` as it is the latest value measured

## Details

Variants of time based variables depends on the behavior of the measure and how it is internally stored.

What we call behavior is what a measure implies regarding same bucket insertion and what is hapenning in next buckets:

- Additive tb-var are added, each value put in a bucket is added to it, aggregated buckets adds their values, and the value put in a bucket has no impact on the following buckets
- Latest tb-var are different, only the latest value is kept (latest in terms of bucket), aggregated buckets keep the latest value of the bucket and the value put in a bucket is the value for all next buckets unless another value is added.

Moreover, there are also different ways to store the data in the `tb-var`:

- `deltas` are used for scarce data, when there are few points among the buckets which are concerned with a value change
- `contiguous` is closer to a regular array. It is more efficient for variables with dense value changes.
- `appended` is for measures done in the order of the buckets, as in a simulation, however far the buckets are from each other. It exists for `latest` and `cumulative` variables. A measure before the last measured bucket is accepted, but slow.

### tb-var-additive-deltas

Creates an `additive` `tb-var` storing the values with `deltas`.

Data that are additive over buckets:

- `default-value` is the default value for new or empty buckets, it should be the `0` of your `+` operator.
- If a value is set to an empty bucket, the value is replacing the `default-value`.
- If a value is already stored in that bucket, it will be added to the existing value.
- The values should be numerical (they should support `+`).
- A `default-value` that is not a number builds no variable: `nil` is returned with a logged warning, and `validate-default-value` tells why.

  For instance, a production is additive, since a new production recorded in the same scenario-time is added to the previous one.

  This form is optimized for variables that has few values over the horizon, as it is storing only deltas, so only change in the value.

### Default

Returns the default value for that `tb-var`.

### Measures

A measure is a pair of a value and a bucket. As described in previous section, its intention, its meaning is different regarding the type of `tb-var` you've built. For example, we discusses `additive` and `latest` strategy.

When a measure, call the `measure` function, use `get-measures` to have values back:
```clojure
(require '[auto-opti.tb-var :as opti-tb])

(-> (opti-tb/tb-var-latest-deltas 0)
    (opti-tb/measure 5 7)
    (opti-tb/get-measures [3 4 5 6 7]))
;; => [0 0 7 7 7]
```

Note that:

- Buckets with no data returns the default value
- `get-measures`  has a list of buckets, of course you can replace this with a `(range 10)` if you'd like all buckets between `0` and `10`.

### Aggregator

Use an aggregator to group buckets. For instance, you have some measures done at the day level but you'd like to compute a weekly value. Build an aggregator, then a `tb-var` that measures through it:
```clojure
(require '[auto-opti.tb-var :as opti-tb]
         '[auto-opti :as-alias opti])

(def weekly
  (opti-tb/aggregator [#::opti{:start-bucket 0
                               :step 7}]))

(-> (opti-tb/tb-var-aggregated weekly (opti-tb/tb-var-additive-deltas))
    (opti-tb/measure 1 2)
    (opti-tb/measure 5 3)
    (opti-tb/measure 8 4)
    (opti-tb/get-measures (range 14)))
;; => [5 4]
```

Buckets `0` to `6` make the first week, buckets `7` to `13` the second one: `get-measures` returns one value per week covered by the buckets, here the sums `5` and `4`.

### Period

`tb-var-filtered` sees a `tb-var` over the buckets `[from;to[` only, and returns `nil` outside. A `nil` bound limits nothing: use `6 nil` to ignore a warm-up ending at bucket `6`.
```clojure
(require '[auto-opti.tb-var :as opti-tb])

(def level
  (-> (opti-tb/tb-var-latest-appended)
      (opti-tb/measure 2 67)
      (opti-tb/measure 5 70)
      (opti-tb/measure 7 80)))

(def warm-level (opti-tb/tb-var-filtered level 6 nil))

[(opti-tb/get-measures warm-level (range 9))
 (opti-tb/mean level 0 9)
 (opti-tb/mean warm-level 0 9)]
;; => [[nil nil nil nil nil nil 70 80 80] 71.57142857142857 76.66666666666667]
```

Note that:

- the level at bucket `6` is the one measured before, at bucket `5`. A cumulative `tb-var` starts again at the beginning of the period instead
- `mean` counts each value as long as it lasts, and ignores the buckets without value. `total` sums what is measured in an additive or a cumulative `tb-var`, and the value at each bucket of a `latest` one, here `501` for `level`, `duration` counts the buckets with a value
- the initial `tb-var` is not changed: the same one can be seen over several periods

### Stays

The values of a `latest` variable can be anything, for instance the entities waiting in a queue. Each value lasts until the next one, so `stays` tells from when to when each of them was there:
```clojure
(require '[auto-opti.tb-var :as opti-tb])

(-> (opti-tb/tb-var-latest-appended)
    (opti-tb/measure 2 [:part-2])
    (opti-tb/measure 3 [:part-2 :part-3])
    (opti-tb/measure 6 [:part-3])
    (opti-tb/measure 7 [])
    (opti-tb/stays 0 10))
;; => [{:key :part-2 :from 2 :to 6} {:key :part-3 :from 3 :to 7}]
```

Only the stays begun and ended in the period are returned.

### Types

All data are stored with the type you put in it:
```clojure
(require '[auto-opti.tb-var :as opti-tb])

(mapv type
      (-> (opti-tb/tb-var-latest-deltas 0)
          (opti-tb/measure 10 1)
          (opti-tb/measure 11 10/3)
          (opti-tb/measure 12 10.33)
          (opti-tb/get-measures [10 11 12])))
;; => [java.lang.Long clojure.lang.Ratio java.lang.Double]
```

Note that the type of data store in the `tb-var` completly depends on what you've set in it. Even better, the values may be heterogneous. Of course, when you start to manipulate them (like aggregation, average, ...), you may affect the type of numerical values. It is user responsability to force it again if needed.
