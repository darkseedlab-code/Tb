package com.example.util

/**
 * Utility that generates robust client-side JavaScript snippets for inspecting
 * DOM elements, retrieving attributes, bounding rectangles, and interactive states.
 */
object DomInspector {

    fun buildGetElementJs(selector: String, attribute: String? = null): String {
        val safeSel = selector.replace("\\", "\\\\").replace("'", "\\'")
        val safeAttr = attribute?.replace("\\", "\\\\")?.replace("'", "\\'") ?: "null"

        return """
            (function() {
                try {
                    var el = document.querySelector('$safeSel');
                    if (!el) {
                        return JSON.stringify({ found: false, selector: '$safeSel' });
                    }
                    var attrs = {};
                    if (el.attributes) {
                        for (var i = 0; i < el.attributes.length; i++) {
                            var a = el.attributes[i];
                            attrs[a.name] = a.value;
                        }
                    }
                    var rect = el.getBoundingClientRect();
                    var style = window.getComputedStyle(el);
                    var isVisible = !(style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0' || (rect.width === 0 && rect.height === 0));

                    var data = {
                        found: true,
                        selector: '$safeSel',
                        tagName: el.tagName ? el.tagName.toLowerCase() : '',
                        id: el.id || '',
                        className: el.className || '',
                        name: el.name || '',
                        type: el.type || '',
                        value: el.value !== undefined ? String(el.value) : null,
                        text: el.innerText !== undefined ? el.innerText.trim() : (el.textContent || '').trim(),
                        href: el.href || null,
                        src: el.src || null,
                        disabled: !!el.disabled,
                        checked: !!el.checked,
                        visible: isVisible,
                        outerHTML: el.outerHTML ? el.outerHTML.slice(0, 10000) : null,
                        innerHTML: el.innerHTML ? el.innerHTML.slice(0, 10000) : null,
                        rect: {
                            x: Math.round(rect.x),
                            y: Math.round(rect.y),
                            width: Math.round(rect.width),
                            height: Math.round(rect.height),
                            top: Math.round(rect.top),
                            left: Math.round(rect.left)
                        },
                        attributes: attrs
                    };

                    var reqAttr = '$safeAttr';
                    if (reqAttr && reqAttr !== 'null') {
                        var val = null;
                        if (reqAttr === 'text' || reqAttr === 'innerText') {
                            val = data.text;
                        } else if (reqAttr === 'html' || reqAttr === 'innerHTML') {
                            val = el.innerHTML;
                        } else if (reqAttr === 'outerHTML') {
                            val = el.outerHTML;
                        } else if (reqAttr in data) {
                            val = data[reqAttr];
                        } else if (el.hasAttribute && el.hasAttribute(reqAttr)) {
                            val = el.getAttribute(reqAttr);
                        } else if (reqAttr in el) {
                            val = el[reqAttr];
                        }
                        data.attribute = reqAttr;
                        data.attributeValue = (val !== undefined && val !== null) ? String(val) : null;
                    }
                    return JSON.stringify(data);
                } catch (e) {
                    return JSON.stringify({ found: false, error: e.message, selector: '$safeSel' });
                }
            })();
        """.trimIndent()
    }

    fun buildGetElementsJs(selector: String, limit: Int = 50): String {
        val safeSel = selector.replace("\\", "\\\\").replace("'", "\\'")
        val maxLimit = limit.coerceIn(1, 200)

        return """
            (function() {
                try {
                    var list = document.querySelectorAll('$safeSel');
                    var results = [];
                    var max = Math.min(list.length, $maxLimit);
                    for (var i = 0; i < max; i++) {
                        var el = list[i];
                        var attrs = {};
                        if (el.attributes) {
                            for (var j = 0; j < el.attributes.length; j++) {
                                var a = el.attributes[j];
                                attrs[a.name] = a.value;
                            }
                        }
                        var rect = el.getBoundingClientRect();
                        results.push({
                            index: i,
                            tagName: el.tagName ? el.tagName.toLowerCase() : '',
                            id: el.id || '',
                            className: el.className || '',
                            name: el.name || '',
                            type: el.type || '',
                            value: el.value !== undefined ? String(el.value) : null,
                            text: el.innerText !== undefined ? el.innerText.trim().slice(0, 150) : (el.textContent || '').trim().slice(0, 150),
                            href: el.href || null,
                            src: el.src || null,
                            attributes: attrs,
                            rect: {
                                x: Math.round(rect.x),
                                y: Math.round(rect.y),
                                width: Math.round(rect.width),
                                height: Math.round(rect.height)
                            }
                        });
                    }
                    return JSON.stringify({
                        status: 'ok',
                        selector: '$safeSel',
                        count: list.length,
                        returned: results.length,
                        elements: results
                    });
                } catch(e) {
                    return JSON.stringify({ status: 'error', error: e.message, selector: '$safeSel' });
                }
            })();
        """.trimIndent()
    }

    fun buildGetDomSummaryJs(): String {
        return """
            (function() {
                try {
                    var links = document.querySelectorAll('a');
                    var inputs = document.querySelectorAll('input, textarea, select');
                    var buttons = document.querySelectorAll('button, input[type=submit], input[type=button]');
                    var headings = document.querySelectorAll('h1, h2, h3, h4, h5, h6');
                    var forms = document.querySelectorAll('form');
                    var images = document.querySelectorAll('img');

                    var headingList = [];
                    for (var i = 0; i < Math.min(headings.length, 10); i++) {
                        headingList.push({ tag: headings[i].tagName.toLowerCase(), text: headings[i].innerText.trim() });
                    }

                    var inputList = [];
                    for (var i = 0; i < Math.min(inputs.length, 25); i++) {
                        var inp = inputs[i];
                        inputList.push({
                            tag: inp.tagName.toLowerCase(),
                            name: inp.name || '',
                            id: inp.id || '',
                            type: inp.type || '',
                            placeholder: inp.placeholder || '',
                            value: inp.value || ''
                        });
                    }

                    var buttonList = [];
                    for (var i = 0; i < Math.min(buttons.length, 15); i++) {
                        var btn = buttons[i];
                        buttonList.push({
                            tag: btn.tagName.toLowerCase(),
                            text: (btn.innerText || btn.value || '').trim().slice(0, 50),
                            id: btn.id || '',
                            className: btn.className || '',
                            disabled: !!btn.disabled
                        });
                    }

                    return JSON.stringify({
                        status: "ok",
                        title: document.title,
                        url: window.location.href,
                        readyState: document.readyState,
                        counts: {
                            links: links.length,
                            inputs: inputs.length,
                            buttons: buttons.length,
                            headings: headings.length,
                            forms: forms.length,
                            images: images.length
                        },
                        headings: headingList,
                        inputs: inputList,
                        buttons: buttonList
                    });
                } catch(e) {
                    return JSON.stringify({ status: "error", error: e.message });
                }
            })();
        """.trimIndent()
    }

    /**
     * Unwraps and sanitizes JSON string returned by WebView.evaluateJavascript.
     * evaluateJavascript frequently returns the JS result wrapped inside quotes as a JSON string literal.
     */
    fun cleanJsonResult(raw: String?): String {
        if (raw == null || raw == "null") return """{"found":false,"error":"null result"}"""
        val trimmed = raw.trim()
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length >= 2) {
            try {
                val parsed = org.json.JSONTokener(trimmed).nextValue()
                if (parsed is String) {
                    return parsed.trim()
                }
            } catch (_: Exception) {
                return trimmed.substring(1, trimmed.length - 1)
                    .replace("\\\"", "\"")
                    .replace("\\n", "\n")
                    .replace("\\r", "\r")
                    .replace("\\t", "\t")
                    .replace("\\\\", "\\")
                    .trim()
            }
        }
        return trimmed
    }
}
