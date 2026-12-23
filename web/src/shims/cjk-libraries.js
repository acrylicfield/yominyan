// Replaces ext/lib/hangul-js.js and ext/lib/kanji-processor.js, which Yomitan's own build creates.
// Only its Korean and Japanese text rules use them, and Yominyan looks up neither language.

export const Hangul = {
    disassemble: (text) => [...text],
    assemble: (characters) => [...characters].join(''),
};

export const convertVariants = (text) => text;
