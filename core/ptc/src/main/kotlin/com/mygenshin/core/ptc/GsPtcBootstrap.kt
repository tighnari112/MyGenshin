package com.mygenshin.core.ptc

/**
 * Injected read/write Genshin SDK (`gs.*`) and `console.log` bridge for QuickJS-NG PTC sandbox.
 *
 * Every `gs.*` method invokes the native Kotlin host synchronously on the sandbox worker thread
 * and returns plain JS objects/arrays; in JavaScript `await gs.box.list()` and `gs.box.list()`
 * BOTH work cleanly.
 */
object GsPtcBootstrap {
    val SOURCE: String = """
        const __formatArg = (v) => {
          if (typeof v === 'string') return v;
          try { return JSON.stringify(v); } catch (_) { return String(v); }
        };
        globalThis.console = Object.freeze({
          log: (...args) => __gs_host_log(args.map(__formatArg).join(' ')),
          info: (...args) => __gs_host_log(args.map(__formatArg).join(' ')),
          warn: (...args) => __gs_host_log('[WARN] ' + args.map(__formatArg).join(' ')),
          error: (...args) => __gs_host_log('[ERROR] ' + args.map(__formatArg).join(' ')),
        });
        globalThis.print = (...args) => console.log(...args);

        function __call(toolName, args) {
          const raw = __gs_host_call(toolName, JSON.stringify(args === undefined ? {} : args));
          const parsed = JSON.parse(raw);
          if (parsed && parsed.__ptc_error) {
            throw new Error(parsed.__ptc_error);
          }
          return parsed;
        }

        globalThis.gs = Object.freeze({
          account: Object.freeze({
            getActive: () => __call('account.getActive', {}),
            getDailyNote: () => __call('account.getDailyNote', {}),
            getSignInStatus: () => __call('account.getSignInStatus', {}),
          }),
          box: Object.freeze({
            list: (filter) => __call('box.list', filter || {}),
            getCharacter: (nameOrId) => __call('box.getCharacter', { query: nameOrId }),
            getEnkaShowcase: (uidOrOpts, refresh) => {
              if (uidOrOpts && typeof uidOrOpts === 'object') {
                return __call('box.getEnkaShowcase', uidOrOpts);
              }
              return __call('box.getEnkaShowcase', { uid: uidOrOpts || '', refresh: !!refresh });
            },
            getEnkaCharacter: (nameOrId, uid, refresh) =>
              __call('box.getEnkaCharacter', { query: nameOrId, uid: uid || '', refresh: !!refresh }),
            evaluateArtifacts: (nameOrId, opts) => {
              const base = (opts && typeof opts === 'object') ? Object.assign({}, opts, { query: nameOrId }) : { query: nameOrId };
              return __call('box.evaluateArtifacts', base);
            },
          }),
          wiki: Object.freeze({
            search: (query, category) => __call('wiki.search', { query, category: category || '' }),
            getCharacter: (nameOrId, opts) => {
              const base = (opts && typeof opts === 'object') ? Object.assign({}, opts, { query: nameOrId }) : { query: nameOrId };
              return __call('wiki.getCharacter', base);
            },
            getCharacterMultipliers: (nameOrId, levels) =>
              __call('wiki.getCharacterMultipliers', { query: nameOrId, levels: levels === undefined ? null : levels }),
            getWeapon: (nameOrId) => __call('wiki.getWeapon', { query: nameOrId }),
            getArtifact: (nameOrId) => __call('wiki.getArtifact', { query: nameOrId }),
            getDailyDomains: (day) => __call('wiki.getDailyDomains', day ? { day } : {}),
            getEvents: () => __call('wiki.getEvents', {}),
            searchGlossary: (query, opts) => {
              const base = (opts && typeof opts === 'object') ? Object.assign({}, opts, { query }) : { query };
              return __call('wiki.searchGlossary', base);
            },
            searchEncyclopedia: (query, limit) => __call('wiki.searchEncyclopedia', { query, limit: limit || 6 }),
            getEncyclopediaPage: (title, keywordOrOpts) => {
              if (keywordOrOpts && typeof keywordOrOpts === 'object') {
                return __call('wiki.getEncyclopediaPage', Object.assign({}, keywordOrOpts, { title }));
              }
              return __call('wiki.getEncyclopediaPage', { title, keyword: keywordOrOpts || '' });
            },
            searchObc: (query, limit) => __call('wiki.searchObc', { query, limit: limit || 6 }),
            getObcEntry: (id, keywordOrOpts) => {
              if (keywordOrOpts && typeof keywordOrOpts === 'object') {
                return __call('wiki.getObcEntry', Object.assign({}, keywordOrOpts, { id: String(id) }));
              }
              return __call('wiki.getObcEntry', { id: String(id), keyword: keywordOrOpts || '' });
            },
          }),
          community: Object.freeze({
            searchAll: (query, limit) => __call('community.searchAll', { query, limit: limit || 5 }),
            searchPosts: (query, limit) => __call('community.searchPosts', { query, limit: limit || 6 }),
            getPost: (postId, keywordOrOpts) => {
              if (keywordOrOpts && typeof keywordOrOpts === 'object') {
                return __call('community.getPost', Object.assign({}, keywordOrOpts, { post_id: String(postId) }));
              }
              return __call('community.getPost', { post_id: String(postId), keyword: keywordOrOpts || '' });
            },
          }),
          calc: Object.freeze({
            characterStats: (nameOrId, level, ascended) =>
              __call('calc.characterStats', { query: nameOrId, level: level ?? 90, ascended: !!ascended }),
            weaponStats: (nameOrId, level, ascended) =>
              __call('calc.weaponStats', { query: nameOrId, level: level ?? 90, ascended: !!ascended }),
            buildMaterials: (params) => __call('calc.buildMaterials', params || {}),
            artifactCritValue: (artifacts) => __call('calc.artifactCritValue', { artifacts: artifacts || [] }),
            damageExpectation: (params) => __call('calc.damageExpectation', params || {}),
            compareBuilds: (params) => __call('calc.compareBuilds', params || {}),
            reactionTable: (level) => __call('calc.reactionTable', { char_level: level ?? 90 }),
            wishPlan: (params) => __call('calc.wishPlan', params || {}),
          }),
          chronicle: Object.freeze({
            getOverview: () => __call('chronicle.getOverview', {}),
            getAbyss: (schedule) => __call('chronicle.getAbyss', { schedule: schedule || 'current' }),
          }),
          plan: Object.freeze({
            list: () => __call('plan.list', {}),
            addCharacterPlan: (params) => __call('plan.addCharacterPlan', params || {}),
            addWeaponPlan: (params) => __call('plan.addWeaponPlan', params || {}),
          }),
          gacha: Object.freeze({
            getStats: (uid) => __call('gacha.getStats', uid ? { uid } : {}),
          }),
          team: Object.freeze({
            listSaved: () => __call('team.listSaved', {}),
            save: (plan) => __call('team.save', plan || {}),
          }),
          ui: Object.freeze({
            catalog: Object.freeze({
              list: (tier) => __call('ui.catalog.list', { tier: tier || '' }),
              describe: (component) => __call('ui.catalog.describe', { component: component || '' }),
              guide: (topic) => __call('ui.catalog.guide', { topic: topic || 'overview' }),
            }),
            validate: (payload, extension) => __call('ui.validate', { payload, extension: extension || null }),
            emit: (payload, extension) => __call('ui.emit', { payload, extension: extension || null }),
          }),
        });
    """.trimIndent()
}
