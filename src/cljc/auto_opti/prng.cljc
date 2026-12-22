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
   [auto-opti.seed                   :as opt-seed]))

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

(defn as-int
  "Returns an integer generated with `prng` between `[min-int; max-int[`."
  [prng min-int max-int]
  (when (and min-int max-int) (opt-prng-stateful/rnd-int prng min-int max-int)))

(defn with-int-pair
  "`(f i j)`, with `i` and `j` a pair of random integers drawn with `prng` between `[min-int; max-int[`, e.g. a point of a
  grid. The intent is a pair, a point of dimension 2: the place to treat it so that the pair is uniform, should a
  generator need it. Builds no pair, the fastest way to draw one.

  `nil`, nothing drawn, when a bound is missing."
  [prng min-int max-int f]
  (when (and min-int max-int)
    (f (opt-prng-stateful/rnd-int prng min-int max-int)
       (opt-prng-stateful/rnd-int prng min-int max-int))))

(defn as-int-pair
  "Returns a pair of random integer between `[min-int; max-int[`, see [[with-int-pair]]."
  [prng min-int max-int]
  (with-int-pair prng min-int max-int (fn [i j] [i j])))

(defn as-ints
  "Draw `n` random integers with `prng`, between `[min-int; max-int[`."
  [prng n min-int max-int]
  (when (and min-int max-int n) (opt-prng-stateful/as-ints prng n min-int max-int)))

(defn as-double
  "Returns a double generated with `prng` between `[min-double; max-double[`."
  [prng min-double max-double]
  (when (and min-double max-double) (opt-prng-stateful/rnd-double prng min-double max-double)))

(defn with-double-pair
  "`(f x y)`, with `x` and `y` a pair of random doubles drawn with `prng` between `[min-double; max-double[`, e.g. the
  coordinates of a point. The intent is a pair, a point of dimension 2: the place to treat it so that the pair is
  uniform, should a generator need it. Builds no pair, the fastest way to draw one.

  `nil`, nothing drawn, when a bound is missing."
  [prng min-double max-double f]
  (when (and min-double max-double)
    (f (opt-prng-stateful/rnd-double prng min-double max-double)
       (opt-prng-stateful/rnd-double prng min-double max-double))))

(defn as-double-pair
  "Returns a pair of random doubles between `[min-double; max-double[`, see [[with-double-pair]]."
  [prng min-double max-double]
  (with-double-pair prng min-double max-double (fn [x y] [x y])))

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
