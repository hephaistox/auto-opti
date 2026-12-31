# Crit Comp

The `crit-comp` compares two criteria, it stands for criteria comparison. In optimizaition and simulation this is used to crawl solutions and find automatically the best according to that criteria.

For instance, the best solution could be the one with the lowest end time (often called makespan), or the one with the lower cost, with the higher occupation rate of a critical machine, ...

## Why another criteria library?

The main reasons are:

- The optimization chain is flexible: it implies being able to switch easily from one criteria to another with a parameter map,
- Most comparisons are standard and their implementation should be available off the shelf cpu-time optimized and be battle-tested.

## Quickstart

Use `crit-comp-fn` to create the function to compare two criteria. This function - called `crit-fn` compares the first parameter to the second one. The returned value is `:better`, `:worse` or `:equal`:
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti :as-alias opti])

(def crit-fn
  (-> #::opti{:crit-comp-name :smaller}
      opti-crit/crit-comp-fn))

[(crit-fn 12 13)
 (crit-fn 13 12)
 (crit-fn 13 13)]
;; ==> [:better :worse :equal]
```

## Usage

A criteria comparison orders criteria, and so the solutions that carry them:

- All comparisons return a value among `:better`, `:worse` or `:equal`.
- They return `:nc` when the criteria are not comparable: a missing criterion, or a partial order (`:strict`).

## Numeric comparisons

The comparisons below concern numeric values, i.e. when the criteria to compare is numerical.

### smaller

For `smaller` comparison, the best criteria are the smaller ones:
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti :as-alias opti])

(def smaller-fn
  (opti-crit/crit-comp-fn #::opti{:crit-comp-name :smaller}))

[(smaller-fn 12 20)
 (smaller-fn 12 12)
 (smaller-fn 20 12)]
;; ==> [:better :equal :worse]
```

### bigger

For `bigger` comparison, the best criteria are the bigger ones:
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti :as-alias opti])

(def bigger-fn
  (opti-crit/crit-comp-fn #::opti{:crit-comp-name :bigger}))

[(bigger-fn 12 20)
 (bigger-fn 12 12)
 (bigger-fn 20 12)]
;; ==> [:worse :equal :better]
```

## Map criteria

The comparisons below concern map criteria, i.e. when the criteria to compare is a map, potentially containing multiple data.

A map criteria is useful for:

- storing other information in the criteria, useful for explanation, debugging, ...
- enabling multi-criteria, that all are necessary to compare the solutions ...

### hierarchise

Use `:hierarchise` when multiple values make the criteria but their relative importance is totally ordered.

Let's take an example and consider two criteria:
```clojure
(def crit1 {:a 13 :b 2 :c 100})
(def crit2 {:a 13 :b 2 :c 99})
```
A hierarchised comparison of that criteria could be:

- First compare `crit1` and `crit2` on their `:a` value. `crit1` is better if value is smaller.
- If there is a tie, compare `crit1` and `crit2` on their `:b` value. `crit1` is better if value is smaller.
- ...

If all values are equal, the two criteria are equal and comparison returns `:equal`.

This comparison is implemented with `:hierarchise`, and criteria order is specified with `:order` parameter:
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti :as-alias opti])

(def hierarchise-fn
   (opti-crit/crit-comp-fn #::opti{:order [#::opti{:crit-comp-name :smaller :crit-name :b}
                                           #::opti{:crit-comp-name :smaller :crit-name :a}
                                           #::opti{:crit-comp-name :smaller :crit-name :c}]
                                   :crit-comp-name :hierarchise}))

[(hierarchise-fn {:a 13 :b 2 :c 100} {:a 13 :b 1 :c 100})
 (hierarchise-fn {:a 13 :b 2 :c 100} {:a 13 :b 2 :c 100})
 (hierarchise-fn {:a 13 :b 2 :c 100} {:a 13 :b 3 :c 103})]
;; ==> [:worse :equal :better]
```

The `:order` explains the order to use to examine criteria. Each `:order`'s element specify:

   - A `crit-name` defining what key to compare,
   - The `crit-comp-name` to tell what comparison method to use
   - and the rest of the map used to specify parameters as required by `crit-comp-name`.

So changing the `:crit-comp-name` to `:bigger` is changing the result to the opposite:
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti :as-alias opti])

(def hierarchise-fn
   (opti-crit/crit-comp-fn #::opti{:order [#::opti{:crit-comp-name :bigger :crit-name :b}
                                           #::opti{:crit-comp-name :bigger :crit-name :a}
                                           #::opti{:crit-comp-name :bigger :crit-name :c}]
                                   :crit-comp-name :hierarchise}))

[(hierarchise-fn {:a 13 :b 2 :c 100} {:a 13 :b 1 :c 100})
 (hierarchise-fn {:a 13 :b 2 :c 100} {:a 13 :b 2 :c 100})
 (hierarchise-fn {:a 13 :b 2 :c 100} {:a 13 :b 3 :c 103})]
;; ==> [:better :equal :worse]
```

No comparator is built, `crit-comp-fn` returns `nil` and logs a warning, when the `crit-comp-name` of an element of the order is missing or absent from the registry, or when its parameters are refused. `valid-crit-comp` details why, by position in the order.

### weighted-sum

A weighted sum of a criteria map multiplies the values of the criteria by weights. Then the smaller weight is better.

This is typically used when the criteria is a cost, a time, and that we can translate all values into the criteria.
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti :as-alias opti])

(def crit-fn
  (opti-crit/crit-comp-fn #::opti{:crit-comp-name :weighted-sum
                                  :weights {:a 10 :b 20}}))

[(crit-fn {:a 0 :b 1}{:a 0 :b 1})
 (crit-fn {:a 0 :b 1}{:a 10 :b 1})
 (crit-fn {:a 0 :b 1}{:a -10 :b 1})]
;=> [:equal :better :worse]
```

The weighted sum is mainly defined with the `:weight` attribute which associates a weight to each criterion. When weight are `{:a 10 :b 20}`, it means that `{:a 1 :b 3}` is evaluated to `10*1+20*3\=70`.

Note that:

- If you'd like the higher weighted sum to be better, simply change weights by their opposite: (`{:a 10 :b 20}` is replaced with `{:a -10 :b -20}`).
- Missing weights are defaulted to `0`, the corresponding criteria is then skipped.
- When a weighted criterion is missing or `nil`, the comparison returns `:nc`: a solution without cost is not the cheapest.
- All weights with `nil` or `0` values are consuming cpu when function is built, not when it's comparing two criteria.

### Strict

A criteria is strictly better (i.e. returns `:better`) than another if it is worse on none of its values. This is particularly useful in multi objectives to remove dominated solutions.
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti :as-alias opti])

(def strict-fn
  (opti-crit/crit-comp-fn #::opti{:crit-comp-name :strict
                                  :crit-names [:b :a]}))

(strict-fn {:a 15
            :b 15
            :c 25}
           {:a 14
            :b 16
            :c 25})
;; ==> :nc
```

In other words, a strict comparison is close to a hierarchical one, excepts:

- the order of the criteria is not important
- all values are compared, and the comparison returns `:nc` when the first criteria is better on one value and worse on another, or when a value is missing

## Advanced

### Build your own registry

The registry implements a wide variety of situations already but you may want to add your own comparison. For this you need to implement:
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[malli.core :as m]
         '[auto-opti :as-alias opti])

(def my-registry
  (-> opti-crit/default-registry
      (assoc :bigger2
             {:doc "A naive implementation"
              :params-schema :map
              :f (fn [_]
                   ;; Potential parameter preparation and precalculations should be done here.
                   (fn [crit1 crit2]
                     (cond
                       (> crit1 crit2) :better
                       (= crit1 crit2) :equal
                       :else :worse)))})))

(def my-crit-fn
  (opti-crit/crit-comp-fn #::opti{:crit-comp-name :bigger2
                                  :registry my-registry}))

[(my-crit-fn 10 12)
 (m/validate opti-crit/registry-schema my-registry)]
;; ==> [:worse true]
```

Note the use of your own registry with the `:registry` parameter, note also that the default registry is available and could be overridden or enriched with some new comparisons.

Use `registry-schema` to check your registry compliance with malli `validate` function.

Don't forget:

- Time optimization: your implementation should be time efficient, as comparisons are called so often in many optimization technology.
- Think about compilation time: the returned function should precompute elements as much as possible.
