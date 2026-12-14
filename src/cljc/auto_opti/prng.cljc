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
   [auto-opti.prng.stateful          :as opt-prng-stateful]))

(def seed-schema
  "Malli schema documenting `::opti/seed`: a uuid, or a string parseable as a uuid."
  [:or
   :uuid
   [:and
    :string
    [:fn {:error/message "not a valid uuid string"}
     #(some? (parse-uuid %))]]])

(defn- ->uuid
  "Coerce a `seed` (uuid or uuid string) to a uuid, nil if it is neither."
  [seed]
  (cond
    (uuid? seed) seed
    (string? seed) (parse-uuid seed)))

(def prng-registry
  "Registry of prngs, with a function turning a seed into an implementation of `opt-prng-stateful/PRNG`.

  * `:xoroshiro128` - portable, returns the exact same values on the JVM and in
    JavaScript, at an efficiency cost.
  * `:xoroshiro128-jvm` / `:xoshiro256-jvm` (JVM only), `:xoroshiro128-js` (JS
    only) - the fastest implementations on each platform. Only the entries
    matching the host platform are registered, so a platform-specific key cannot
    be used across platforms.

  TODO Add metadata to describe each prng: accept-seed, :64-bit, :cross-pf?"
  (merge
   {:xoroshiro128 (fn [{::opti/keys [seed]}] (opt-prng-xoro/make (->uuid seed)))
    :built-in (fn [_] (opt-prng-built-in/make))}
   #?(:clj {:xoroshiro128-jvm (fn [{::opti/keys [seed]}] (opt-prng-xoro-fast/make (->uuid seed)))
            :xoshiro256-jvm (fn [{::opti/keys [seed]}] (opt-prng-xoshiro-256/make (->uuid seed)))}
      :cljs {:xoroshiro128-js (fn [{::opti/keys [seed]}]
                                (opt-prng-xoro-fast/make (->uuid seed)))})))

(defn valid-prng
  "Check that the parameter map `params` builds a `prng`.

  Returns `nil` when valid; otherwise a map describing the problem: `{:error :not-found :prng-name prng-name}`
  when the name is absent from the registry, or `{:seed <humanized-errors>}` when the seed is neither a uuid nor a
  string parseable as a uuid."
  [{::opti/keys [prng-name seed registry]}]
  (let [prng-name (or prng-name :xoroshiro128)
        registry (or registry prng-registry)]
    (cond
      (not (contains? registry prng-name)) {:error :not-found
                                            :prng-name prng-name}
      (some? seed) (when-let [errors (core-schema/validate-data-humanize seed-schema seed)]
                     {:seed errors}))))

(defn prng
  "Creates a `prng` based on a parameter map.

  Returns nil and logs a warning when `params` don't build a prng, see `valid-prng` for the detailed reason."
  [{::opti/keys [prng-name seed registry]
    :as params}]
  (let [prng-name (or prng-name :xoroshiro128)
        registry (or registry prng-registry)]
    (if-let [problem (valid-prng params)]
      (do (core-log/warn-data problem "prng not built, see `auto-opti.prng/valid-prng`") nil)
      ((get registry prng-name)
       (assoc params ::opti/seed (or seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b"))))))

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

(defn as-int-pair
  "Returns a pair of random integer between `[min-int; max-int[`."
  [prng min-int max-int]
  (when (and min-int max-int)
    (let [rnd1 (as-int prng min-int max-int) rnd2 (as-int prng min-int max-int)] [rnd1 rnd2])))

(defn as-ints
  "Draw `n` random integers with `prng`, between `[min-int; max-int[`."
  [prng n min-int max-int]
  (when (and min-int max-int n) (opt-prng-stateful/as-ints prng n min-int max-int)))

(defn as-double
  "Returns a double generated with `prng` between `[min-double; max-double[`."
  [prng min-double max-double]
  (when (and min-double max-double) (opt-prng-stateful/rnd-double prng min-double max-double)))

(defn as-double-pair
  "Returns a pair of random doubles between `[min-double; max-double[`."
  [prng min-double max-double]
  (when (and min-double max-double)
    (let [rnd1 (as-double prng min-double max-double)
          rnd2 (as-double prng min-double max-double)]
      [rnd1 rnd2])))

(defn as-doubles
  "Draw `n` random doubles with `prng`, between `[min-double; max-double[`."
  [prng n min-double max-double]
  (when (and min-double max-double n)
    (repeatedly n #(opt-prng-stateful/rnd-double prng min-double max-double))))
