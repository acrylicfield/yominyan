import {base64ToArrayBuffer} from 'yomitan/js/data/array-buffer-util.js';
import {getLanguageSummaries} from 'yomitan/js/language/languages.js';
import {AudioDownloader} from 'yomitan/js/media/audio-downloader.js';
import {isSingleCharacter, LANGUAGES} from './languages.js';
import {isSamePinyin} from './pinyin.js';

/** How long to look for a recording before the phone reads the word, in milliseconds. */
const MAX_DOWNLOAD_TIME = 8000;

/** Yomitan's downloader, which here also compares recordings of Chinese words with the entry's pinyin. */
class RecordingDownloader extends AudioDownloader {
    async getTermAudioInfoList(source, term, reading, language) {
        // only ChineseClass101 says which reading of a character it plays, such as "háng" or "xíng" for 行
        const isAmbiguous = language.iso === 'zh' && isSingleCharacter(term);
        if (isAmbiguous && source.type !== 'language-pod-101') { return []; }
        return await super.getTermAudioInfoList(source, term, reading, language);
    }

    _validateLanguagePod101Row(languageName, dom, row, term, reading) {
        if (!super._validateLanguagePod101Row(languageName, dom, row, term, reading)) { return false; }

        // some dictionaries write readings in Zhuyin instead
        const hasPinyin = languageName === 'Chinese' && /\p{Script=Latin}/u.test(reading);
        const [pinyin] = hasPinyin ? dom.getElementsByClassName('dc-vocab_romanization', row) : [];
        if (typeof pinyin === 'undefined') { return true; }
        // longer words rarely have two readings, and sources disagree on their neutral tones
        return isSamePinyin(dom.getTextContent(pinyin), reading, !isSingleCharacter(term));
    }
}

/**
 * Plays how a word sounds: a recording from the sources Yomitan uses by default, or the phone's
 * text-to-speech when there is none.
 */
export class WordAudio {
    /** @param {import('./bridge.js').Bridge} bridge */
    constructor(bridge) {
        this._bridge = bridge;
        this._downloader = new RecordingDownloader({fetchAnonymous: (url, options) => this._fetch(url, options)});
        this._player = new Audio();
        /** the recordings played so far, as data URLs */
        this._recordings = new Map();
        /** changes with every `play`, so an unfinished older one stays silent */
        this._token = null;
    }

    /**
     * @param {{term: string, reading: string}} headword
     * @param {string} code the word's language, as in `LANGUAGES`
     * @returns {Promise<boolean>} false when there is neither a recording nor a voice
     */
    async play({term, reading}, code) {
        const token = {};
        this._token = token;
        this._player.pause();

        const recording = await this._findRecording(term, reading, code);
        if (this._token !== token) { return true; }
        if (recording !== null && await this._playRecording(recording)) { return true; }
        if (this._token !== token) { return true; }

        const {voice, hasKanaReadings} = LANGUAGES.find((language) => language.code === code);
        const text = hasKanaReadings && reading.length > 0 ? reading : term;
        return await this._bridge.speak(text, voice);
    }

    /** @returns {Promise<boolean>} whether the WebView can play the recording */
    async _playRecording(url) {
        try {
            this._player.src = url;
            await this._player.play();
            return true;
        } catch (error) {
            return false;
        }
    }

    /** @returns {Promise<?string>} a data URL */
    async _findRecording(term, reading, code) {
        // Yomitan has no recordings for a language it does not know, such as Slovak
        const summary = getLanguageSummaries().find(({iso}) => iso === code);
        if (typeof summary === 'undefined') { return null; }
        // Lingua Libre files Chinese recordings under Mandarin, and Yomitan asks for all of Chinese
        const language = code === 'zh' ? {...summary, iso639_3: 'cmn'} : summary;

        const key = [code, term, reading].join('\n');
        if (this._recordings.has(key)) { return this._recordings.get(key); }
        try {
            const download = this._downloader.downloadTermAudio([], null, term, reading, null, language, true);
            const {data, contentType} = await withTimeout(download, MAX_DOWNLOAD_TIME);
            const url = `data:${contentType ?? 'audio/mpeg'};base64,${data}`;
            this._recordings.set(key, url);
            return url;
        } catch (error) {
            return null;
        }
    }

    /** Does what Yomitan's `RequestBuilder` does, through the app, because the page has no network access. */
    async _fetch(url, {method, headers = {}, body}) {
        const result = await this._bridge.fetch({
            url: encodeURI(decodeURIComponent(url)),
            method,
            contentType: headers['Content-Type'] ?? null,
            body: body?.toString() ?? null,
        });
        if (result === null) { throw new Error(`No answer from ${url}`); }

        const responseHeaders = result.contentType === null ? {} : {'Content-Type': result.contentType};
        const response = new Response(base64ToArrayBuffer(result.body), {status: result.status, headers: responseHeaders});
        // links in a page are relative to its address, which the constructor cannot set
        Object.defineProperty(response, 'url', {value: result.url});
        return response;
    }
}

function withTimeout(promise, milliseconds) {
    const timeout = new Promise((_resolve, reject) => {
        setTimeout(() => { reject(new Error('Timeout')); }, milliseconds);
    });
    return Promise.race([promise, timeout]);
}
