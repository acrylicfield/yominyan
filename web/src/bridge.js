/**
 * Calls into the app. Kotlin adds `YominyanBridge` to the page (ResultsBridge.kt); its methods take
 * and return JSON strings and block until the answer is ready.
 */
export class Bridge {
    /**
     * @param {Record<string, (request?: any) => any>} native
     */
    constructor(native) {
        this._native = native;
    }

    /**
     * Runs one database query for many items at once.
     *
     * @param {'findTermsBulk'|'findTermsExactBulk'|'findTermsBySequenceBulk'|'findTermMetaBulk'|'findTagMetaBulk'|'reverseSearch'} method
     * @param {object} request
     * @returns {object[]}
     */
    query(method, request) {
        return JSON.parse(this._native[method](JSON.stringify(request)));
    }

    /** @returns {{theme: 'light'|'dark', backgroundColor: string}} */
    getSettings() {
        return JSON.parse(this._native.getSettings());
    }

    /**
     * Every imported dictionary, as Yomitan's `Summary` type.
     *
     * @returns {import('dictionary-importer').Summary[]}
     */
    getDictionaryInfo() {
        return JSON.parse(this._native.getDictionaryInfo());
    }

    /**
     * The enabled dictionaries, highest priority first.
     *
     * @returns {{title: string, sourceLanguage: string, targetLanguage: string}[]}
     */
    getEnabledDictionaries() {
        return JSON.parse(this._native.getEnabledDictionaries());
    }

    /** @returns {string} */
    getCustomCss() {
        return this._native.getCustomCss();
    }

    /**
     * Looks up a word the user tapped inside an entry.
     *
     * @param {string} query
     */
    openQuery(query) {
        this._native.openQuery(query);
    }

    /**
     * Opens the main app: its search with `query`, or its dictionaries when `query` is empty.
     *
     * @param {string} query
     */
    openInApp(query) {
        this._native.openInApp(query);
    }

    /**
     * Reports that results are on the page, with the page's height in CSS pixels.
     *
     * @param {number} height
     */
    onResultsHeight(height) {
        this._native.onResultsHeight(height);
    }

    /** @param {string} message */
    log(message) {
        this._native.log(message);
    }
}
