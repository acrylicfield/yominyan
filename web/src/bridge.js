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
        /** what waits for the answers to `_request`, by the number of the request */
        this._pending = new Map();
        this._requestCount = 0;
        /** the answer to `getDictionaryInfo`, which is long and which every lookup needs */
        this._dictionaryInfo = null;
        /** the answer to `getDictionariesWithTermMeta` */
        this._dictionariesWithTermMeta = null;
    }

    /**
     * Runs one database query for many items at once.
     *
     * @param {'findTermsBulk'|'findTermsExactBulk'|'findTermsBySequenceBulk'|'findTermMetaBulk'|'findKanjiBulk'|'findKanjiMetaBulk'|'findTagMetaBulk'|'reverseSearch'|'findKnownHeadwords'|'findAccentedHeadwords'|'findKnownWords'} method
     * @param {object} request
     * @returns {object[]}
     */
    query(method, request) {
        return JSON.parse(this._native[method](JSON.stringify(request)));
    }

    /** @returns {{theme: 'light'|'dark', backgroundColor: string, primaryColor: string, fontSize: number, findsSimilarWords: boolean, inflectionRows: boolean}} */
    getSettings() {
        return JSON.parse(this._native.getSettings());
    }

    /**
     * Every imported dictionary, as Yomitan's `Summary` type.
     *
     * @returns {import('dictionary-importer').Summary[]}
     */
    getDictionaryInfo() {
        this._dictionaryInfo ??= JSON.parse(this._native.getDictionaryInfo());
        return this._dictionaryInfo;
    }

    /**
     * The enabled dictionaries that have frequencies, pitches or pronunciations. Most have none, and
     * every query costs time, also one that finds nothing.
     *
     * @returns {Set<string>} their titles
     */
    getDictionariesWithTermMeta() {
        this._dictionariesWithTermMeta ??= new Set(JSON.parse(this._native.getDictionariesWithTermMeta()));
        return this._dictionariesWithTermMeta;
    }

    /** Asks the app for the dictionaries again from now on, because they changed. */
    refresh() {
        this._dictionaryInfo = null;
        this._dictionariesWithTermMeta = null;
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
     * Copies the text to the clipboard and says so.
     *
     * @param {string} text
     */
    copy(text) {
        this._native.copy(text);
    }

    /** Opens the list of dictionaries in the app. */
    openDictionaries() {
        this._native.openDictionaries();
    }

    /** Reports that results are on the page. */
    onResults() {
        this._native.onResults();
    }

    /** @param {string} message */
    log(message) {
        this._native.log(message);
    }

    /**
     * Sends a request over the network, which the page itself cannot reach.
     *
     * @param {{url: string, method: string, contentType: ?string, body: ?string}} request
     * @returns {Promise<?{url: string, status: number, contentType: ?string, body: string}>} the answer with
     *   its address after redirects and its body in Base64; null without a connection
     */
    fetch(request) {
        return this._request('fetch', request);
    }

    /**
     * Reads the text aloud with the phone's text-to-speech.
     *
     * @param {string} text
     * @param {string} voice the language to read it in, as a BCP 47 tag
     * @returns {Promise<boolean>} false when the phone has no voice for the language
     */
    speak(text, voice) {
        return this._request('speak', {text, voice});
    }

    /** Takes the app's answer to a `fetch` or `speak`. */
    finishRequest(id, result) {
        this._pending.get(id)?.(result);
        this._pending.delete(id);
    }

    /** Asks for something that takes longer, so the page goes on until `finishRequest`. */
    _request(method, request) {
        const id = ++this._requestCount;
        return new Promise((resolve) => {
            this._pending.set(id, resolve);
            this._native[method](id, JSON.stringify(request));
        });
    }
}
