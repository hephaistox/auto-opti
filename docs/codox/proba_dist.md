# Distribution

Generate distribution law.

## Quick start

The distribution law creation is as simple as creating a parameter map and call `distribution`.
```clojure
(require '[auto-opti.proba-dist :as opti-dst]
         '[auto-opti            :as-alias opti])

(def d
   (->  #::opti{:a 10 :b 20}
        opti-dst/distribution))

(repeatedly 3 (fn [] (opti-dst/draw d)))
; => (10.259487949155279 15.809362733890147 19.889697194003965)
```

This returns a uniform distribution law in `[10;20[`, the default law, drawn with the default `xoroshiro128` prng and its default seed.

## Why another distribution law

First to leverage the PRNG we built. And also to gather in one library the bricks optimization needs, made to work together.

## Usage

### Comprehensive example

A uniform law with every parameter explicit: the prng, the law, its bounds and the seed.
```clojure
(require '[auto-opti.proba-dist :as opti-dst]
         '[auto-opti.maths      :as opt-maths]
         '[auto-opti            :as-alias opti])

(def d
  (->  #::opti{:prng-name :xoroshiro128
               :dstb-name :uniform
               :a 0
               :b opt-maths/interop-max-integer
               :seed #uuid "55008b82-85ca-4439-a629-89e227b4a565"}
       opti-dst/distribution))

(repeatedly 3 (fn [] (opti-dst/draw d)))
;; => (2.106919601357748E9 1.8038702761873143E9 1.0082529470527699E9)
```

Now you have control on every value.

### Use a specific prng

It is possible to leverage a PRNG created in another context with the `:prng` parameter. This is especially useful if you have more than one distribution in your model, so you share your seed across different needs.

```clojure
(require '[auto-opti.proba-dist :as opti-dst]
         '[auto-opti.prng       :as opti-prng]
         '[auto-opti.maths      :as opt-maths]
         '[auto-opti            :as-alias opti])

(def prng
  (-> #::opti{:prng-name :xoroshiro128
              :seed #uuid "55008b82-85ca-4439-a629-89e227b4a565"}
      opti-prng/prng))

(def d
  (->  #::opti{:prng prng
               :dstb-name :uniform
               :a 0
               :b opt-maths/interop-max-integer}
       opti-dst/distribution))

(repeatedly 3 (fn [] (opti-dst/draw d)))
;; => (2.106919601357748E9 1.8038702761873143E9 1.0082529470527699E9)
```

Note that:

- the results are exactly the same than the previous example, as the prng has the same seed. That said, creating a new distribution will continue to use the same prng and then return a different randomness.
- the `:prng` parameter is higher priority and is used if provided.

### Characteristics

Simple characteristics of distribution are available:
```clojure
(require '[auto-opti.proba-dist :as opti-dst]
         '[auto-opti.prng       :as opti-prng]
         '[auto-opti.maths      :as opt-maths]
         '[auto-opti            :as-alias opti])

(def prng
  (-> #::opti{:prng-name :xoroshiro128
              :seed #uuid "55008b82-85ca-4439-a629-89e227b4a565"}
      opti-prng/prng))

(def d
  (->  #::opti{:prng prng
               :dstb-name :uniform
               :a 0
               :b opt-maths/interop-max-integer}
       opti-dst/distribution))

[(opti-dst/draw d)
 (opti-dst/draws d 3)
 (opti-dst/minimum d)
 (opti-dst/maximum d)
 (opti-dst/quantile d 0.2)
 (opti-dst/median d)
 (opti-dst/cumulative d 0.3)]
;; => [2.106919601357748E9 (1.8038702761873143E9 1.0082529470527699E9 2.3733752539164284E8) 0 2.147483647E9 4.2949672940000004E8 1.0737418235E9 1.396983862573739E-10]
```

### Resolve

Resolving is useful to turn a map describing a distribution law into an actual value.

```clojure
(require '[auto-opti.proba-dist :as opti-dst]
         '[auto-opti.prng       :as opti-prng]
         '[auto-opti.maths      :as opt-maths]
         '[auto-opti            :as-alias opti])

(def prng
  (-> #::opti{:prng-name :xoroshiro128
              :seed #uuid "55008b82-85ca-4439-a629-89e227b4a565"}
      opti-prng/prng))

(def d
  (->  #::opti{:prng prng
               :dstb-name :uniform
               :a 0
               :b opt-maths/interop-max-integer}
       opti-dst/distribution))

[(opti-dst/resolve d)
 (opti-dst/resolve 2.3)]
;; => [2.106919601357748E9 2.3]
```

## Advanced

- [Main distributions](https://en.wikipedia.org/wiki/List_of_probability_distributions)
- [normal distribution](https://en.wikipedia.org/wiki/Normal_distribution)
- [discrete uniform distribution](https://en.wikipedia.org/wiki/Discrete_uniform_distribution)
- [Poisson binomial distribution](https://en.wikipedia.org/wiki/Poisson_binomial_distribution)
- [noncentral chi-squared distribution](https://en.wikipedia.org/wiki/Noncentral_chi-squared_distribution)
