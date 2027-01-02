# Prng

A [pseudo random number generator](https://en.wikipedia.org/wiki/Pseudorandom_number_generator) (i.e. `PRNG`) is a tool for modeling **randomness** in electronic computers.

In practice, it’s a mathematical sequence generator that produces numbers that look random.

## Why a new `PRNG` library

`auto-opti` library offers a generator with these - as far as we know - unique characteristics:

 - Reproductibility: user can generate the same sequence of generated numbers again and again,
 - Produces identical sequences across all supported execution environments (java vs javascript).
 - Behavior is fully parameterized with a map:
   - Changing the `PRNG` should be as easy as updating the parameter map,
     - There are periodic breakthroughs (e.g., in 2006) still reshape the field,
     - No single `PRNG` is universally superior,
   - Changing the `seed` should be as easy as updating the parameter map,
 - With better performances
   - The `PRNGs` built into programming languages (Java, JavaScript, …) are rarely best-in-class,
   - In terms of execution speed,
   - In terms of uniformity,
 - Truly cross-platform `PRNGs` are uncommon (32- vs 64-bit architectures, frontend vs backend), and built-in `PRNGs` are generally not cross-platform.

The `auto-opti` library addresses these issues by introducing a parameter map with default `PRNG` implementations.

## Quick start

Function `prng` creates a `PRNG` based on the parameter map, that has default values and could be empty:
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
   (-> {}
      opti-prng/prng))

 [(opti-prng/as-int prng* 10 100)
  (opti-prng/as-int prng* 10 100)
  (opti-prng/as-int prng* 10 100)]
;; ==> [56 59 89]
```

- All `as-int` function returns now a integer value between `10` and `100`.
- Values returned are always the same sequence as the seed is the same (it is defaulted, but specified).

## Different Prng usages

### Draw a random number

After the `PRNG` creation, use `as-int` to create an integer or `as-double` to create a double. Both functions expects the range minimum and maximum in their parameters:
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> {}
      opti-prng/prng))

(vector (opti-prng/as-int prng* 10 100)
        (opti-prng/as-double prng* 10.0 100.0))
;; ==> [56 62.28426460501133]
```

### Pair of values

The `as-int-pair` and `as-double-pair` functions return two values of the requested type, drawn one after the other.
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> {}
      opti-prng/prng))

(vector (opti-prng/as-int-pair prng* 10 100)
        (opti-prng/as-double-pair prng* 10.0 100.0))
;; ==> [[56 59] [99.00727474603568 44.32935272914683]]
```

### A set of random values

The `as-ints` and `as-doubles` functions are helpers to return more than one value.
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> {}
      opti-prng/prng))

(vector (opti-prng/as-ints prng* 3 10 100)
        (opti-prng/as-doubles prng* 3 10.0 100.0))
;; ==> [(56 59 89) (44.32935272914683 47.020137246995276 99.99216829772887)]
```

## Manipulating the seed

When the `PRNG` creation, it starts with a seed, the one you have provided or a default one if you did not.

The `prng` is a statefull object that returns a new random value with each `as-*` function call. To repeat the pseudo random sequence, `opti-prng` offers many options:

### Reuse the same seed

You can first use the same `seed` for two different `PRNG`, so they both return the same values:
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> #::opti{:seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"}
      opti-prng/prng))

(def prng2*
  (-> #::opti{:seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"}
      opti-prng/prng))

(vector (opti-prng/as-int prng* 10 100)
        (opti-prng/as-double prng* 10.0 100.0)
        (opti-prng/as-int prng2* 10 100)
        (opti-prng/as-double prng2* 10.0 100.0))
;; ==> [56 62.28426460501133 56 62.28426460501133]
```

### Give each task its own seed

One seed is enough for a whole experiment. `auto-opti.seed/at-address` takes it with a path of keywords and numbers, and gives another seed: always the same for the same path, in Clojure and in ClojureScript, on any machine and in any order.

Here, two solutions are evaluated on the replication 2. The second one draws many more breakdowns, and still sees the same demand:
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti.seed :as opti-seed]
         '[auto-opti :as-alias opti])

(def seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b")

(defn prng-at
  [address]
  (opti-prng/prng {::opti/seed (opti-seed/at-address seed address)}))

(defn demand
  [replication nb-breakdowns]
  (let [breakdown (prng-at [:evaluation replication :breakdown])
        demand (prng-at [:evaluation replication :demand])]
    (dotimes [_ nb-breakdowns] (opti-prng/as-int breakdown 0 100))
    (opti-prng/as-int demand 0 1000)))

(= (demand 2 1) (demand 2 50))
;; ==> true
```

- What must see the same draws has the same path: neither the solution nor the run of the optimizer is in the path of an evaluation, so all solutions are compared on the same draws.
- The choices of the optimizer have their own path, `[:optimization 1]` for its run 1. With several scenarios, start both paths with the number of the scenario, `[3 :evaluation 2 :demand]`.
- For many paths with the same beginning, compute its seed once, then only the last step, with `auto-opti.seed/child`: see below.
- Two generators built without a seed start from the same default one, so they give the same draws: give each one its path.

The seeds of `[:evaluation 0]`, `[:evaluation 1]`... without hashing `:evaluation` each time:
```clojure
(require '[auto-opti.seed :as opti-seed])

(def seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b")

(def evaluation-seed (opti-seed/at-address seed [:evaluation]))

(= (map #(opti-seed/child evaluation-seed %) (range 1000))
   (map #(opti-seed/at-address seed [:evaluation %]) (range 1000)))
;; ==> true
```

### `from-seed`

`from-seed` returns a new `PRNG` starting again from the seed, so it returns the same pseudo random number sequence.
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> #::opti{:seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"}
      opti-prng/prng))

(def tmp
  (vector (opti-prng/as-int prng* 10 100)
          (opti-prng/as-double prng* 10.0 100.0)))

(def prng2*
  (opti-prng/from-seed prng*))

(vector tmp
        (vector
         (opti-prng/as-int prng2* 10 100)
         (opti-prng/as-double prng2* 10.0 100.0)))
;; ==> [[56 62.28426460501133] [56 62.28426460501133]]
```

Note that the new `PRNG` starts from the seed, even if some numbers were drawn before.

### `uuid-seed`

With `uuid-seed` you can extract a `PRNG` seed and start again the pseudo random number sequence. This is useful to persist the seed as a uuid in a file or a database.
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> #::opti{:prng-name :xoroshiro128
                   :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"}
      opti-prng/prng))

(def tmp
  (vector (opti-prng/as-int prng* 10 100)
          (opti-prng/as-double prng* 10.0 100.0)))

(def prng2*
  (-> #::opti{:prng-name :xoroshiro128
                   :seed (opti-prng/uuid-seed prng*)}
      opti-prng/prng))

(vector tmp
        (vector
         (opti-prng/as-int prng2* 10 100)
         (opti-prng/as-double prng2* 10.0 100.0)))
;; ==> [[56 62.28426460501133] [56 62.28426460501133]]
```

### `reset`

The `reset` function returns the `PRNG` to the initial state it had when created, producing the same pseudo-random sequence.
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> #::opti{:prng-name :xoroshiro128
                   :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"}
      opti-prng/prng))

(def tmp
  (vector (opti-prng/as-int prng* 10 100)
          (opti-prng/as-double prng* 10.0 100.0)))

(def prng2*
  (opti-prng/reset prng*))

(vector tmp
        (vector
         (opti-prng/as-int prng2* 10 100)
         (opti-prng/as-double prng2* 10.0 100.0)))
;; ==> [[56 62.28426460501133] [56 62.28426460501133]]
```

## Switching the `PRNG` implementation

All previous examples were using the default `PRNG` implementation which is xoroshiro128. Turning into a different implementation is simply done with the `::opti/prng-name` parameter that can take one of the registry's value:
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> #::opti{:prng-name :built-in
                   :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"}
      opti-prng/prng))

(vector (opti-prng/as-int prng* 10 100)
        (opti-prng/as-double prng* 10.0 100.0))
```

The built-in implementation ignores the seed, so results are different for each execution: they are not shown here.

## Best practise

For robust randomness, specify both `prng-name` and `seed`:
```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti :as-alias opti])

(def prng*
  (-> #::opti{:prng-name :xoroshiro128
                   :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"}
      opti-prng/prng))

(vector (opti-prng/as-int prng* 10 100)
        (opti-prng/as-double prng* 10.0 100.0))
;; ==> [56 62.28426460501133]
```

## Advanced setup

### Create your own `PRNG`

You can add some new prngs in the existing registry and then leverage the library's features.

For this, you need to create your generator first, it should implement the `auto-opti.prng/stateful/PRNG`'s interface. Then, you should include your `PRNG` to the registry (called `opti-prng/prng-registry`) and use it.

```clojure
(require '[auto-opti.prng :as opti-prng]
         '[auto-opti.prng.stateful :as opt-prng-stateful]
         '[auto-opti :as-alias opti])

(defrecord My-PRNG []
  opt-prng-stateful/PRNG
  (from-seed [_] (throw (ex-info "Not implemented." {})))
  (copy [_] (throw (ex-info "Not implemented." {})))
  (jump [this] this)
  (reset [_]
    (throw
     (ex-info
      "Not implemented. Leverage another prng or implement https://github.com/trystan/random-seed"
      {})))
  (uuid-seed [_] nil)
  (rnd-int [_ a b] (+ a (rand-int (- b a))))
  (rnd-double [_ a b] (+ a (* (rand) (- b a)))))

(def my-registry
  (-> opti-prng/prng-registry
      (assoc :my-generator (fn [_] (->My-PRNG)))))

(def my-prng
  (-> #::opti{:prng-name :my-generator
                   :registry my-registry
                   :seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"}
      opti-prng/prng))

[(instance? My-PRNG my-prng)
 (<= 10 (opti-prng/as-int my-prng 10 100) 99)]
;; ==> [true true]
```

### Jump

With `jump`, one can improve values statistical independance like the `PRNG` state is a complete different seed. Most best in class `PRNG` implementation offer a proper way to do this effeciently. And it's `PRNG` implementer's concern to do it.
When you don't use jump, you may:

- Either get the next value, and we know that two consecutive values may have some biases.
- Either start with a completetly different seed, that impose to store many seeds.

With jump function, you continue with the initial seed but increase statistical independence with previous.
