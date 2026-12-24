# Design Decisions

## Decision 0 - Optimization DSL

Optimization has specific needs over mathematical calculations, prng, and so on. So we sugget to create its own set of features, ready to be assembled in a low level DSL.

### Decision

All specific need of optimization are gathered in an optimization library, the so-called `auto-opti` library.

### Rationale

- Even if there are always some time to save with some more specific technologies, we believe at Hephaistox that flexibility is much more important.
- Some CPU execution time could be saved if the library would be written in languages like C, C++, and so on. But modern hardwares and software
- Specific solutions of some parts could always be done later on, but these optimizations are most of the time useless and being able to tweak optimization methods, simulation models is more important than optimizing time.

The cost of flexibility is leveraged by higher workload, but it is mitigated by an higher ability to fine tune parameters, to rewrite the model and do some optimization or write some distributed optimizations.

### Consequence

This library is written to gather these features, all meant to be ready to work together.

## Decision 1 - Optimization flexibilty

### Decision

Make the optimization chain flexible

### Rationale

- Changing a model, its optimization method, its parameters, its evalution criteria, all of that is what is searched for in the design process. This is mainly what is critical to sell.
- Parameter maps are an open mechanism and every data can be enriched
- Precalculation can turn that parameters into a compiled version of the algorithm.
- Registries are defaulted with standard and simple behaviors, every user can enrich the registry for its own needs.
- Formal checks could be done on the parameters to check user
- That parameters are easy to turn into ML or UI.

### Consequence

Optimization chain is mainly setup with parameter maps and registries.

## Decision 2 - Java efficiency, javascript compliancy

### Decision

Optimization should be possible in all platform and return the same results as far as possible, especially regarding randomness.

### Rationale

  - Optimization in clojurescript should be possible for simple UI implementation, to limit workload

### Consequence

- Write code in cljc files
- Conditional readers help to create the same results for both clojure and clojurescript
- Clojurescript IEEE floating numbers are not used as it, but limited to mimic java version

## Decision 3 - Validate when building, never when using

### Decision

The configuration of a brick (model, parameters, registry entry) is checked once, by its dedicated validation function (`valid-eval` and `valid-pars`, `valid-crit-comp`, `valid-prng`, `valid-distribution`, `validate-default-value`...), called by the function that builds it (`eval-map`, `crit-comp-fn`, `prng`, `distribution`...). What is built trusts its configuration and does not check it again.

### Rationale

- An evaluation or a comparison is called millions of times: a check in it is paid at each call, for a configuration that does not change.
- A check in two places ends up with two different rules, and the one in the evaluation returns `nil` without telling why.
- The validation function describes the error, field by field; the built function can't.

### Consequence

- A refused configuration builds nothing: `nil` and a logged warning, the detail on demand.
- Calling directly an `eval-fn` or the `:f` of a comparator, without its builder, is at the caller's own risk: a wrong parameter may throw.
- Data received at each call (representation, criteria) are checked where they enter the chain (`valid-rep`), not in each brick.
- Cases that have a meaning are not validation, and stay in the built function: a missing criterion is not comparable (`:nc`), an evaluation without draw has no solution, an optional function may be absent.
