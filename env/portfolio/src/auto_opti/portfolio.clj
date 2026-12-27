(ns auto-opti.portfolio
  "The demonstration portfolio (socle:REQ-BWB-001): each feature of auto-opti whose result can be seen, in each of its
  significant states.

      clojure -M:portfolio

  Writes static pages in `target/portfolio`, opened by a browser without any server nor script, and `audit.json`, the
  list of the pages `tools/audit.mjs` checks. A distribution, a generator or a comparator of a registry that no page
  shows is a failure, as is a value that can't be drawn. It is not delivered."
  (:require
   [auto-opti                     :as-alias opti]
   [auto-opti.crit-comp           :as opt-crit-comp]
   [auto-opti.portfolio.svg       :as svg]
   [auto-opti.prng                :as opt-prng]
   [auto-opti.prng.stateful       :as opt-prng-stateful]
   [auto-opti.proba-dist          :as opt-dstb]
   [auto-opti.problems.montecarlo :as opt-mc]
   [auto-opti.sample              :as opt-sample]
   [auto-opti.tb-var              :as opt-tb-var]
   [clojure.java.io               :as io]
   [clojure.set                   :as set]
   [clojure.string                :as str]))

(def ^:private seed #uuid "9fa7b74d-2414-4815-9cfd-a7b9af715b6a")

(defn- all-shown!
  "Throws when an entry of the `registry` is not among the names `shown`."
  [what registry shown]
  (when-let [missing (seq (set/difference (set (keys registry)) (set shown)))]
    (throw (ex-info (str what " missing from the portfolio: " (str/join ", " (sort missing)))
                    {:missing missing}))))

(defn- share [v] (str (svg/number (* 100.0 v)) " %"))

;; ********************************************************************************
;; Distributions
;; ********************************************************************************

(def ^:private nb-draws 2000)

(def ^:private real-laws
  [[:uniform {::opti/a 2
              ::opti/b 6}]
   [:normal {::opti/location 10
             ::opti/scale 2}]
   [:exponential {::opti/rate 0.5}]
   [:beta {::opti/alpha 2
           ::opti/beta 5}]
   [:beta {::opti/alpha 0.5
           ::opti/beta 0.5}]
   [:gamma {::opti/shape 3
            ::opti/scale 2}]
   [:weibull {::opti/shape 1.5
              ::opti/scale 2}]
   [:log-normal {::opti/location 0
                 ::opti/scale 0.5}]
   [:chi-squared {::opti/k 4}]
   [:f {::opti/d1 5
        ::opti/d2 12}]
   [:t {::opti/v 5}]
   [:cauchy {::opti/location 0
             ::opti/scale 1}]
   [:pareto {::opti/scale 1
             ::opti/shape 3}]])

(def ^:private integer-laws
  [[:uniform-int {::opti/a 1
                  ::opti/b 7}]
   [:normal-integer {::opti/location 10
                     ::opti/scale 2}]
   [:exponential-integer {::opti/rate 0.3}]
   [:binomial {::opti/n 12
               ::opti/p 0.4}]
   [:beta-binomial {::opti/n 12
                    ::opti/alpha 2
                    ::opti/beta 3}]
   [:poisson {::opti/lambda 4}]])

(def ^:private category-laws
  "The parameters, then the probability of each value."
  [[:bernoulli {::opti/p 0.3}
    [[false 0.7] [true 0.3]]]
   [:categorical {::opti/category-probabilities {:rouge 0.5
                                                 :vert 0.3
                                                 :bleu 0.2}}
    [[:rouge 0.5] [:vert 0.3] [:bleu 0.2]]]])

(def ^:private vector-laws
  "The parameters, then the mean of each component."
  [[:dirichlet {::opti/alphas [2 3 5]}
    [0.2 0.3 0.5]]
   [:multinomial {::opti/n 10
                  ::opti/probs [0.2 0.3 0.5]}
    [2 3 5]]
   [:dirichlet-multinomial {::opti/n 10
                            ::opti/alphas [2 3 5]}
    [2 3 5]]])

(defn- law
  [dstb-name params]
  (opt-dstb/distribution (assoc params ::opti/dstb-name dstb-name ::opti/seed seed)))

(defn- law-title
  [dstb-name params]
  (str (name dstb-name)
       " ("
       (str/join ", "
                 (for [[k v] params] (str (name k) " " (if (number? v) (svg/number v) (pr-str v)))))
       ")"))

(def ^:private drawn-and-expected
  (svg/legend ["fill-1" (str nb-draws " tirages")] ["line-2" "annoncé par la loi"]))

(defn- summary-facts
  [d]
  (let [{:keys [min median max iqr]} (opt-dstb/summary d)]
    [["minimum" min] ["médiane" median] ["maximum" max] ["écart interquartile" iqr]]))

(defn- frequencies-chart
  "The share of the draws in each of the `slots`, `{:from :to :drawn :expected :text}`, and the share expected."
  [label slots ticks]
  (svg/chart {:label label
              :x-range [(:from (first slots)) (:to (last slots))]
              :y-range [0 (* 1.1 (reduce max (mapcat (juxt :drawn :expected) slots)))]
              :x-ticks ticks}
             (fn [x y]
               (let [expected (for [{:keys [from to expected]} slots]
                                [(/ (+ from to) 2.0) expected])]
                 [(for [{:keys [from to drawn expected text]} slots]
                    (svg/bar x
                             y
                             from
                             to
                             drawn
                             (str text " : tiré " (share drawn) ", annoncé " (share expected))))
                  (svg/line x y "line-2" expected)
                  (svg/dots x y "line-2" expected)]))))

(defn- real-law
  "Between the quantiles 1 % and 99 %, a law without bound having no last value."
  [[dstb-name params]]
  (let [d (law dstb-name params)
        low (double (opt-dstb/quantile d 0.01))
        high (double (opt-dstb/quantile d 0.99))
        nb 24
        step (/ (- high low) nb)
        by-slot (frequencies (map #(long (Math/floor (/ (- % low) step)))
                                  (opt-dstb/draws d nb-draws)))
        title (law-title dstb-name params)]
    (apply svg/state
           title
           (frequencies-chart (str "Tirages de la loi " title " et la répartition annoncée")
                              (for [i (range nb)
                                    :let [from (+ low (* i step))
                                          to (+ from step)]]
                                {:from from
                                 :to to
                                 :drawn (/ (get by-slot i 0) (double nb-draws))
                                 :expected (- (opt-dstb/cumulative d to)
                                              (opt-dstb/cumulative d from))
                                 :text (str "de " (svg/number from) " à " (svg/number to))})
                              nil)
           drawn-and-expected
           (summary-facts d))))

(def ^:private continuous-cumulative
  "The laws of integers whose median, cumulative and quantiles are those of the law of real numbers."
  #{:uniform-int :normal-integer :exponential-integer})

(defn- integer-law
  [[dstb-name params]]
  (let [d (law dstb-name params)
        values (range (long (opt-dstb/quantile d 0.001)) (inc (long (opt-dstb/quantile d 0.999))))
        by-value (frequencies (map long (opt-dstb/draws d nb-draws)))
        title (law-title dstb-name params)]
    (apply
     svg/state
     title
     (frequencies-chart (str "Tirages de la loi " title " et la répartition annoncée")
                        (for [v values]
                          {:from (- v 0.5)
                           :to (+ v 0.5)
                           :drawn (/ (get by-value v 0) (double nb-draws))
                           :expected (- (opt-dstb/cumulative d v) (opt-dstb/cumulative d (dec v)))
                           :text v})
                        (for [v (take-nth (inc (quot (count values) 12)) values)] [v v]))
     drawn-and-expected
     (cond-> (summary-facts d)
       (continuous-cumulative dstb-name)
       (conj ["répartition annoncée" "celle de la loi de nombres réels, pas des entiers tirés"])))))

(defn- expected-bars
  "A bar for each of the `named` values, `[text drawn expected]`, and a mark on what is expected."
  [label unit named]
  (svg/chart {:label label
              :x-range [-0.5 (- (count named) 0.5)]
              :y-range [0 (* 1.1 (reduce max (mapcat rest named)))]
              :x-ticks (map-indexed (fn [i [text]] [i text]) named)}
             (fn [x y]
               (map-indexed (fn [i [text drawn expected]]
                              [(svg/bar
                                x
                                y
                                (- i 0.3)
                                (+ i 0.3)
                                drawn
                                (str text " : tiré " (unit drawn) ", annoncé " (unit expected)))
                               (svg/line x y "line-2" [[(- i 0.4) expected] [(+ i 0.4) expected]])])
                            named))))

(defn- category-law
  [[dstb-name params probabilities]]
  (let [d (law dstb-name params)
        drawn (frequencies (opt-dstb/draws d nb-draws))
        title (law-title dstb-name params)]
    (svg/state title
               (expected-bars
                (str "Tirages de la loi " title " et leur probabilité")
                share
                (for [[v p] probabilities]
                  [(if (keyword? v) (name v) (str v)) (/ (get drawn v 0) (double nb-draws)) p]))
               drawn-and-expected
               ["médiane" (str (opt-dstb/median d))])))

(defn- vector-law
  [[dstb-name params means]]
  (let [draws (opt-dstb/draws (law dstb-name params) nb-draws)
        title (law-title dstb-name params)]
    (svg/state
     title
     (expected-bars (str "Moyenne de chaque composante des tirages de la loi " title)
                    svg/number
                    (map-indexed (fn [i mean] [(str "composante " (inc i))
                                               (double (opt-sample/average (map #(nth % i) draws)))
                                               mean])
                                 means))
     (svg/legend ["fill-1" (str "moyenne de " nb-draws " tirages")] ["line-2" "annoncé par la loi"])
     ["un tirage" (str/join " ; " (map svg/number (first draws)))])))

(defn- distributions
  []
  (all-shown! "Distribution"
              opt-dstb/distribution-registry
              (map first (concat real-laws integer-laws category-laws vector-laws)))
  [["Lois de nombres réels" (map real-law real-laws)]
   ["Lois de nombres entiers" (map integer-law integer-laws)]
   ["Lois de catégories" (map category-law category-laws)]
   ["Lois de vecteurs" (map vector-law vector-laws)]])

;; ********************************************************************************
;; Generators
;; ********************************************************************************

(defn- generator
  [prng-name]
  (let [prng (opt-prng/prng #::opti{:prng-name prng-name
                                    :seed seed})
        nb 1000
        points (doall (repeatedly nb
                                  (fn [] [(opt-prng-stateful/rnd-double prng 0.0 1.0)
                                          (opt-prng-stateful/rnd-double prng 0.0 1.0)])))]
    (svg/state (name prng-name)
               (svg/chart {:label (str nb " points tirés par le générateur " (name prng-name))
                           :x-range [0 1]
                           :y-range [0 1]}
                          (fn [x y] (svg/dots x y "line-1" points)))
               (svg/legend ["line-1 dots" "un point : deux tirages successifs"])
               ["points" nb]
               ["abscisse moyenne" (opt-sample/average (map first points))]
               ["ordonnée moyenne" (opt-sample/average (map second points))])))

(defn- generators
  []
  [["Tirages uniformes entre 0 et 1" (map generator (sort (keys opt-prng/prng-registry)))]])

;; ********************************************************************************
;; Samples
;; ********************************************************************************

(defn- sample
  [title coll interval]
  (let [slots (sort (opt-sample/freq coll interval))
        [average median midrange] ((juxt opt-sample/average opt-sample/median opt-sample/midrange)
                                   coll)]
    (svg/state title
               (when (seq slots)
                 (let [highest (reduce max (map second slots))]
                   (svg/chart {:label (str title " : valeurs, moyenne, médiane et milieu")
                               :x-range (let [margin (if (next slots) 0 (* 3 interval))]
                                          [(- (ffirst slots) margin)
                                           (+ interval margin (first (last slots)))])
                               :y-range [0 highest]}
                              (fn [x y] [(for [[from nb] slots]
                                           (svg/bar x
                                                    y
                                                    from
                                                    (+ from interval)
                                                    nb
                                                    (str "de " (svg/number from)
                                                         " à " (svg/number (+ from interval))
                                                         " : " nb)))
                                         (for [[class v] [["line-2" average]
                                                          ["line-3 dash" median]
                                                          ["line-0 dash" midrange]]]
                                           (svg/line x y class [[v 0] [v highest]]))]))))
               (svg/legend ["fill-1" "valeurs"]
                           ["line-2" "moyenne"]
                           ["line-3 dash" "médiane"]
                           ["line-0 dash" "milieu"])
               ["valeurs" (opt-sample/n coll)]
               ["moyenne" average]
               ["médiane" median]
               ["milieu" midrange]
               ["écart type" (opt-sample/standard-deviation coll)])))

(defn- samples
  []
  (let [durations (doall (opt-dstb/draws (law :normal
                                              {::opti/location 20
                                               ::opti/scale 3})
                                         400))]
    [["Statistiques d'un échantillon"
      [(sample "Valeurs symétriques" durations 1)
       (sample "Valeurs étirées vers le haut"
               (doall (opt-dstb/draws (law :log-normal
                                           {::opti/location 2
                                            ::opti/scale 0.6})
                                      400))
               2)
       (sample "Quelques valeurs extrêmes" (concat durations [55 58 60]) 2)
       (sample "Une seule valeur" [12] 1)
       (sample "Échantillon vide" [] 1)]]]))

;; ********************************************************************************
;; Convergence of an estimation
;; ********************************************************************************

(defn- darts
  "The first `n` darts of the estimation of π."
  [n]
  (let [prng (opt-prng/prng #::opti{:seed seed})]
    (doall (repeatedly n #(opt-mc/draw-dart prng -1.0 1.0)))))

(defn- convergence
  [title n]
  (let [steps (map-indexed (fn [i step] (assoc step :i (inc i)))
                           (opt-sample/convergence (map #(if (::opt-mc/in? %) 4 0) (darts n))))
        {:keys [mean ci]} (last steps)
        shown (concat (take-nth (inc (quot n 200)) steps) (take-last 1 steps))
        bounded (filter :ci shown)
        clip #(-> %
                  (max 0)
                  (min 5))]
    (svg/state
     title
     (when (seq steps)
       (svg/chart
        {:label (str title " : estimation de π et son intervalle de confiance")
         :x-range [0 n]
         :y-range [0 5]}
        (fn [x y]
          [(when (seq bounded)
             (svg/area x y (for [{:keys [i ci]} bounded] [i (clip (first ci)) (clip (second ci))])))
           (svg/line x y "line-0 dash" [[0 Math/PI] [n Math/PI]])
           (svg/line x y "line-1" (map (juxt :i :mean) shown))
           (when (= 1 n) (svg/dots x y "line-1" [[1 mean]]))])))
     (svg/legend ["line-1" "estimation"] ["band" "intervalle à 95 %"] ["line-0 dash" "π"])
     ["tirages" n]
     ["estimation" mean]
     ["intervalle à 95 %" (if ci (str "de " (str/join " à " (map svg/number ci))) "aucun")])))

(defn- target
  [n]
  (let [{in true
         out false}
        (group-by ::opt-mc/in? (darts n))
        place (juxt ::opt-mc/x ::opt-mc/y)]
    (svg/state (str n " points dans le carré")
               (svg/chart {:label (str n " points tirés dans un carré, ceux du disque à part")
                           :x-range [-1 1]
                           :y-range [-1 1]}
                          (fn [x y] [(svg/dots x y "line-1" (map place in))
                                     (svg/dots x y "line-2" (map place out))]))
               (svg/legend ["line-1 dots" "dans le disque"] ["line-2 dots" "en dehors"])
               ["dans le disque" (count in)]
               ["en dehors" (count out)]
               ["estimation de π" (:mean (opt-mc/estimate (count in) n opt-sample/z-95))])))

(defn- estimations
  []
  [["Convergence d'une moyenne"
    [(convergence "Beaucoup de tirages" 3000)
     (convergence "Peu de tirages" 30)
     (convergence "Un seul tirage, sans intervalle" 1)
     (convergence "Aucun tirage" 0)]]
   ["Tirages de la méthode de Monte-Carlo" [(target 100) (target 1500)]]])

;; ********************************************************************************
;; Time-based variables
;; ********************************************************************************

(def ^:private horizon 20)

(def ^:private measures
  "`[bucket value]`, two of them at the same bucket."
  [[2 3] [2 2] [5 4] [9 1] [14 6]])

(defn- tb-var
  "The value of each bucket: those that hold until the next one are drawn `:steps`, the others as bars."
  [title form variable measures]
  (let [variable
        (reduce (fn [v [bucket data]] (opt-tb-var/measure v bucket data)) variable measures)
        buckets (range horizon)
        values (map #(opt-tb-var/get-measure variable %) buckets)
        highest (max 1 (reduce max values))]
    (svg/state title
               (svg/chart
                {:label (str title " : valeur à chaque tranche de temps")
                 :x-range [0 horizon]
                 :y-range [0 highest]}
                (fn [x y]
                  (if (= :steps form)
                    (svg/line x
                              y
                              "line-1"
                              (mapcat (fn [bucket v] [[bucket v] [(inc bucket) v]]) buckets values))
                    (for [[bucket v] (map vector buckets values)
                          :when (pos? v)]
                      (svg/bar x y bucket (inc bucket) v (str "tranche " bucket " : " v))))))
               (svg/legend [(if (= :steps form) "line-1" "fill-1") "valeur"])
               ["mesures"
                (if (seq measures)
                  (str/join ", " (for [[bucket data] measures] (str data " à " bucket)))
                  "aucune")])))

(defn- time-based
  []
  (let [by-five #(-> [#::opti{:start-bucket 0
                              :end-bucket horizon
                              :step 5}]
                     opt-tb-var/aggregator
                     (opt-tb-var/tb-var-aggregated (opt-tb-var/tb-var-additive-deltas)))]
    [["Grandeurs datées"
      [(tb-var "Additive : une production" :bars (opt-tb-var/tb-var-additive-deltas) measures)
       (tb-var "Dernière valeur : un stock" :steps (opt-tb-var/tb-var-latest-deltas 0) measures)
       (tb-var "Cumulée : un total" :steps (opt-tb-var/tb-var-cumulative-deltas) measures)
       (tb-var "Additive, regroupée par cinq tranches" :steps (by-five) measures)
       (tb-var "Additive, sans mesure" :bars (opt-tb-var/tb-var-additive-deltas) [])
       (tb-var "Cumulée, sans mesure" :steps (opt-tb-var/tb-var-cumulative-deltas) [])]]]))

;; ********************************************************************************
;; Comparators
;; ********************************************************************************

(def ^:private comparators
  "The title, the parameters, and what is compared of a solution `{:cout :delai}`."
  [["Le plus petit coût" #::opti{:crit-comp-name :smaller} :cout]
   ["Le plus grand coût" #::opti{:crit-comp-name :bigger} :cout]
   ["Le coût, puis le délai"
    #::opti{:crit-comp-name :hierarchise
            :order [#::opti{:crit-comp-name :smaller
                            :crit-name :cout}
                    #::opti{:crit-comp-name :smaller
                            :crit-name :delai}]}
    identity]
   ["Somme pondérée : deux fois le coût, plus le délai"
    #::opti{:crit-comp-name :weighted-sum
            :weights {:cout 2
                      :delai 1}}
    identity]
   ["Meilleur sur tous les critères"
    #::opti{:crit-comp-name :strict
            :crit-names [:cout :delai]}
    identity]
   ["Le plus petit délai, inconnu ici" #::opti{:crit-comp-name :smaller} :inconnu]])

(defn- comparator-map
  [[title params criteria]]
  (let [compare-solutions (opt-crit-comp/crit-comp-fn params)
        reference {:cout 10
                   :delai 10}
        results (group-by (fn [[cout delai]]
                            (compare-solutions (criteria {:cout cout
                                                          :delai delai})
                                               (criteria reference)))
                          (for [cout (range 21) delai (range 21)] [cout delai]))]
    (svg/state title
               (svg/chart
                {:label (str title
                             " : comparaison de chaque solution à celle de coût 10 et de délai 10")
                 :x-range [-1 21]
                 :y-range [-1 21]
                 :x-ticks (for [v [0 5 10 15 20]] [v (str v)])}
                (fn [x y]
                  (for [[result class]
                        [[:better "line-1"] [:worse "line-2"] [:nc "line-3"] [:equal "line-0"]]]
                    (svg/dots x y (str class " cells") (get results result)))))
               (svg/legend ["line-1 dots" "meilleure"]
                           ["line-2 dots" "moins bonne"]
                           ["line-3 dots" "incomparable"]
                           ["line-0 dots" "égale"])
               ["coût en abscisse, délai en ordonnée" "référence 10 et 10"]
               ["meilleures" (count (:better results))]
               ["moins bonnes" (count (:worse results))]
               ["incomparables" (count (:nc results))]
               ["égales" (count (:equal results))])))

(defn- comparisons
  []
  (all-shown! "Comparator"
              opt-crit-comp/default-registry
              (map (comp ::opti/crit-comp-name second) comparators))
  [["Une solution comparée à une autre" (map comparator-map comparators)]])

;; ********************************************************************************
;; Pages
;; ********************************************************************************

(def pages
  "The portfolio: each file, its title and the function returning its sections, `[title states]`."
  [["distributions.html" "Lois de probabilité" distributions]
   ["generateurs.html" "Générateurs pseudo-aléatoires" generators]
   ["echantillons.html" "Échantillons" samples]
   ["estimations.html" "Estimation par la méthode de Monte-Carlo" estimations]
   ["grandeurs-datees.html" "Grandeurs datées" time-based]
   ["comparateurs.html" "Comparateurs de solutions" comparisons]])

(defn- page
  [title & body]
  (str "<!DOCTYPE html>"
       (svg/html [:html {:lang "fr"}
                  [:head
                   [:meta {:charset "utf-8"}]
                   [:meta {:name "viewport"
                           :content "width=device-width,initial-scale=1"}]
                   [:title (str title " — auto-opti")]
                   [:link {:rel "stylesheet"
                           :href "portfolio.css"}]]
                  [:body [:main [:h1 title] body]]])))

(defn- index
  []
  (page "Portfolio d'auto-opti"
        [:ul
         (for [[file title] pages]
           [:li
            [:a {:href file}
             title]])]))

(defn- feature-page
  [title sections]
  (page title
        [:p
         [:a {:href "index.html"}
          "Retour au portfolio"]]
        (for [[section states] sections]
          [:section
           [:h2 section]
           [:div {:class "states"}
            states]])))

(defn- audit
  "What `tools/audit.mjs` checks: every page, for a computer and for a phone."
  [dir]
  (let [urls (map #(str "\"/" (first %) "\"") pages)]
    (str "{\"baseUrl\": \"file://"
         (.getAbsolutePath (io/file dir))
         "\", \"pages\": [\"/index.html\"], \"a11yPages\": ["
         (str/join ", " (cons "\"/index.html\"" urls))
         "], \"a11yWidths\": [1366, 320], \"thresholds\": {\"usedCodePct\": 0}}\n")))

(defn -main
  "Writes the portfolio in `target/portfolio`."
  [& _]
  (let [dir "target/portfolio"
        write! (fn [file content] (spit (io/file dir file) content))]
    (io/make-parents (io/file dir "index.html"))
    (write! "portfolio.css" (slurp (io/resource "portfolio.css")))
    (doseq [[file title sections] pages] (write! file (feature-page title (sections))))
    (write! "index.html" (index))
    (write! "audit.json" (audit dir))
    (println (str (count pages) " pages in " dir))))
