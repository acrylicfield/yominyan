// Replaces Yomitan's ext/js/dom/simple-dom-parser.js, which needs the parse5 library. Yomitan only uses
// it where there is no DOMParser; a WebView has one.
export class SimpleDOMParser {
    static isSupported() { return false; }
}
