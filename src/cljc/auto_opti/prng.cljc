(ns auto-opti.prng
  "Pseudo random number generator.

  Use this feature to build a `prng` based on a parameter map. This hides the complexity of the different random number generator, as many different implementations exists and none superseeds all others.

  SECURITY - these generators (xoroshiro/xoshiro and the host built-in) are NOT cryptographically secure. Never use them for keys, tokens, password salts, nonces or any security-sensitive randomness; use a CSPRNG instead. Also note the default seed is a fixed uuid, so a `prng` built without an explicit `::opti/seed` always produces the SAME stream - intended for reproducible simulation, but a footgun anywhere uniqueness is assumed."
  (:require
   [auto-core.log                    :as core-log]
   [auto-core.schema                 :as core-schema]
   [auto-opti                        :as-alias opti]
   [auto-opti.prng.impl.built-in     :as opt-prng-built-in]
   [auto-opti.prng.impl.xoroshiro128 :as opt-prng-xoro]
   #?(:clj [auto-opti.prng.impl.xoroshiro128-jvm :as opt-prng-xoro-fast]
      :cljs [auto-opti.prng.impl.xoroshiro128-js :as opt-prng-xoro-fast])
   #?(:clj [auto-opti.prng.impl.xoshiro256-jvm :as opt-prng-xoshiro-256])
   [auto-opti.prng.stateful          :as opt-prng-stateful]
   [auto-opti.prng.stateless         :as opt-prng-stateless]
   [auto-opti.seed                   :as opt-seed])
  #?(:cljs (:require-macros [auto-opti.prng :refer [let-double-pair let-int-pair]])))

(def seed-schema "Malli schema documenting `::opti/seed`, see `auto-opti.seed`." opt-seed/schema)

(def prng-registry
  "Registry of prngs, with a function turning a seed into an implementation of `opt-prng-stateful/PRNG`.

  * `:xoroshiro128` - portable, returns the exact same values on the JVM and in
    JavaScript, at an efficiency cost.
  * `:xoroshiro128-jvm` / `:xoshiro256-jvm` (JVM only), `:xoroshiro128-js` (JS
    only) - the fastest implementations on each platform. Only the entries
    matching the host platform are registered, so a platform-specific key cannot
    be used across platforms.
  * `:fastest` - the fastest of the host platform, `:xoroshiro128-jvm` on the JVM,
    `:xoroshiro128-js` in JavaScript: a name for every platform, its values
    differing from one platform to the other.

  TODO Add metadata to describe each prng: accept-seed, :64-bit, :cross-pf?"
  (merge {:xoroshiro128 (fn [{::opti/keys [seed]}] (opt-prng-xoro/make seed))
          :built-in (fn [_] (opt-prng-built-in/make))}
         {:fastest (fn [{::opti/keys [seed]}] (opt-prng-xoro-fast/make seed))}
         #?(:clj {:xoroshiro128-jvm (fn [{::opti/keys [seed]}] (opt-prng-xoro-fast/make seed))
                  :xoshiro256-jvm (fn [{::opti/keys [seed]}] (opt-prng-xoshiro-256/make seed))}
            :cljs {:xoroshiro128-js (fn [{::opti/keys [seed]}] (opt-prng-xoro-fast/make seed))})))

(def stateless-prng-registry
  "Registry of the prngs existing without state, with a function turning a seed into a value: a draw does not change
  it, it returns the value drawn and the next generator, see `draw-double`. Built when `::opti/stateless?` is true.

  * `:xoroshiro128` - portable, the same values as its version with a state.

  The fastest generators of each platform change their state in place: they have no stateless version."
  {:xoroshiro128 (fn [{::opti/keys [seed]}] (opt-prng-xoro/make-stateless seed))})

(defn- registry-of
  [{::opti/keys [registry stateless?]}]
  (or registry (if stateless? stateless-prng-registry prng-registry)))

(defn valid-prng
  "Check that the parameter map `params` builds a `prng`.

  Returns `nil` when valid; otherwise a map describing the problem: `{:error :not-found :prng-name prng-name}`
  when the name is absent from the registry, with `:stateless? true` when a stateless one was asked, or
  `{:seed <humanized-errors>}` when the seed is not a uuid."
  [{::opti/keys [prng-name seed stateless?]
    :as params}]
  (let [prng-name (or prng-name :xoroshiro128)
        registry (registry-of params)]
    (cond
      (not (contains? registry prng-name)) (cond-> {:error :not-found
                                                    :prng-name prng-name}
                                             stateless? (assoc :stateless? true))
      (and (some? seed) (not (uuid? seed)))
      (when-let [errors (core-schema/validate-data-humanize seed-schema seed)] {:seed errors}))))

(defn prng
  "Creates a `prng` based on a parameter map: `::opti/prng-name` in `::opti/registry`, `prng-registry` by default, or
  `stateless-prng-registry` when `::opti/stateless?` is true, and `::opti/seed`.

  Returns nil and logs a warning when `params` don't build a prng, see `valid-prng` for the detailed reason."
  [{::opti/keys [prng-name seed]
    :as params}]
  (let [prng-name (or prng-name :xoroshiro128)
        registry (registry-of params)]
    (if-let [problem (valid-prng params)]
      (do (core-log/warn-data problem "prng not built, see `auto-opti.prng/valid-prng`") nil)
      ((get registry prng-name) (assoc params ::opti/seed (or seed opt-seed/default))))))

(defn from-seed
  "Returns a new prng with the same seed as this one, starting again at the seed value whatever the draws already done."
  [this]
  (opt-prng-stateful/from-seed this))

(defn jump "Jump to a completly different place." [this] (opt-prng-stateful/jump this))

(defn uuid-seed
  "Returns the seed of the random number generator."
  [this]
  (opt-prng-stateful/uuid-seed this))

(defn reset
  "Returns a prng that starts again at the seed value."
  [this]
  (opt-prng-stateful/reset this))

(defn copy
  "Returns a new prng in the state of `this`, drawing the same values from now on, independently: the draws of one do
  not advance the other, e.g. to keep a state to start again from. The `:built-in` one, which has no state to copy, throws,
  and a stateless one, a value, is returned as is, see `stateless-prng-registry`."
  [this]
  (if (satisfies? opt-prng-stateful/PRNG this) (opt-prng-stateful/copy this) this))

(defn as-int
  "Returns an integer generated with `prng` between `[min-int; max-int[`."
  [prng min-int max-int]
  (when (and min-int max-int) (opt-prng-stateful/rnd-int prng min-int max-int)))

#?(:clj
     (defn- pair-of
       "The expansion of a pair: `x` and `y` drawn one after the other with `rnd` in `[a; b[`, then `body`; `nil`, nothing
  drawn, when a bound is missing, checked only when a bound is not a number written in the code."
       [rnd [x y] prng a b body]
       (let [checked? (not (and (number? a) (number? b)))
             p (gensym "prng")
             a' (gensym "a")
             b' (gensym "b")
             drawn `(let [~x (~rnd ~p ~a' ~b') ~y (~rnd ~p ~a' ~b')] ~@body)]
         `(let [~p ~prng ~a' ~a ~b' ~b] ~(if checked? `(when (and ~a' ~b') ~drawn) drawn)))))

#?(:clj
     (defmacro let-double-pair
       "Evaluates `body` with `x` and `y` bound to a pair of random doubles drawn with `prng` between
  `[min-double; max-double[`, e.g. the coordinates of a point: `(let-double-pair [x y] prng -1.0 1.0 (< (+ (* x x) (* y y)) 1.0))`.

  The intent is a pair, a point of dimension 2: the place to treat it so that the pair is uniform, should a generator
  need it. Expanded in place, it builds no pair: the fastest way to draw one. `nil`, nothing drawn, when a bound is
  missing."
       [[x y] prng min-double max-double & body]
       (pair-of `opt-prng-stateful/rnd-double [x y] prng min-double max-double body)))

#?(:clj
     (defmacro let-int-pair
       "As [[let-double-pair]], `i` and `j` a pair of random integers drawn with `prng` between `[min-int; max-int[`,
  e.g. a cell of a grid."
       [[i j] prng min-int max-int & body]
       (pair-of `opt-prng-stateful/rnd-int [i j] prng min-int max-int body)))

(defn as-int-pair
  "Returns a pair of random integer between `[min-int; max-int[`, see [[let-int-pair]]."
  [prng min-int max-int]
  (let-int-pair [i j] prng min-int max-int [i j]))

(defn as-ints
  "Draw `n` random integers with `prng`, between `[min-int; max-int[`."
  [prng n min-int max-int]
  (when (and min-int max-int n) (opt-prng-stateful/as-ints prng n min-int max-int)))

(defn as-double
  "Returns a double generated with `prng` between `[min-double; max-double[`."
  [prng min-double max-double]
  (when (and min-double max-double) (opt-prng-stateful/rnd-double prng min-double max-double)))

(defn as-double-pair
  "Returns a pair of random doubles between `[min-double; max-double[`, see [[let-double-pair]]."
  [prng min-double max-double]
  (let-double-pair [x y] prng min-double max-double [x y]))

(defn as-doubles
  "Draw `n` random doubles with `prng`, between `[min-double; max-double[`."
  [prng n min-double max-double]
  (when (and min-double max-double n)
    (repeatedly n #(opt-prng-stateful/rnd-double prng min-double max-double))))

(defn draw-double
  "`[x prng']`: `x`, a double drawn with the stateless `prng` in `[min-double; max-double[`, and `prng'`, the generator
  of the next draw, `prng` left as is, see `stateless-prng-registry`."
  [prng min-double max-double]
  [(opt-prng-stateless/peek-double prng min-double max-double) (opt-prng-stateless/next prng)])
