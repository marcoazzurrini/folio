"use strict";
function paginate(location) {
    const page = document.getElementById('folio-page');
    const text = document.getElementById('folio-text');
    if (!text || !page || !page.clientWidth)
        return null;
    text.style.transform = 'none';
    page.scrollLeft = 0;
    // Android pane widths can be fractional CSS pixels. Rounding once per
    // spread moves text past the clip edge in long chapters. Measure the
    // fragmented chapter wrapper after clearing the previous translation.
    const style = getComputedStyle(text);
    const gap = parseFloat(style.columnGap);
    const columns = Number(style.columnCount) || 1;
    const box = text.getBoundingClientRect();
    const left = box.left;
    const fragments = text.firstElementChild?.getClientRects();
    const step = fragments?.[columns];
    const stride = step && step.left > left ? step.left - left : box.width + gap;
    const count = Math.max(1, Math.round((text.scrollWidth + gap) / stride));
    const walker = document.createTreeWalker(text, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
    const items = [];
    let length = 0;
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        if (node.nodeType !== Node.TEXT_NODE && node.nodeName !== 'IMG')
            continue;
        const size = node instanceof Text ? node.length : 1;
        items.push({ node, start: length, size });
        length += size;
    }
    const range = document.createRange();
    function column(index) {
        if (!items.length)
            return 0;
        let low = 0, high = items.length - 1;
        while (low < high) {
            const mid = (low + high + 1) >> 1;
            if (items[mid].start <= index)
                low = mid;
            else
                high = mid - 1;
        }
        const { node, start, size } = items[low];
        if (node.nodeType === Node.TEXT_NODE) {
            const offset = Math.min(index - start, size - 1);
            range.setStart(node, offset);
            range.setEnd(node, offset + 1);
        }
        else
            range.selectNode(node);
        const rect = range.getClientRects()[0] || node.parentElement?.getClientRects()[0];
        return rect ? Math.floor((rect.left - left + 1) / stride) : 0;
    }
    const target = location.fragment && document.getElementById(location.fragment);
    const offset = location.fraction === undefined ? location.offset || 0 : Math.floor(location.fraction * length);
    let current = location.page ?? column(offset);
    if (location.fraction === 1)
        current = count - 1;
    if (target && text.contains(target)) {
        const rect = target.getClientRects()[0];
        if (rect)
            current = Math.floor((rect.left - left + 1) / stride);
    }
    current = Math.max(0, Math.min(count - 1, current));
    function first(n) {
        if (n <= 0)
            return 0;
        if (n >= count)
            return length;
        let lo = 0, hi = length;
        while (lo < hi) {
            const mid = (lo + hi) >> 1;
            if (column(mid) < n)
                lo = mid + 1;
            else
                hi = mid;
        }
        return lo;
    }
    const start = first(current), end = first(current + 1);
    const origin = fragments?.[current * columns]?.left;
    const distance = origin === undefined ? current * stride : origin - left;
    text.style.transform = 'translateX(' + (-distance) + 'px)';
    if (typeof Highlight !== 'undefined' && CSS.highlights) {
        CSS.highlights.clear();
        function addRange(match, from, to) {
            for (const item of items) {
                if (item.start >= to)
                    break;
                if (!(item.node instanceof Text) || item.start + item.size <= from)
                    continue;
                const part = document.createRange();
                part.setStart(item.node, Math.max(0, from - item.start));
                part.setEnd(item.node, Math.min(item.size, to - item.start));
                match.add(part);
            }
        }
        const saved = new Highlight();
        for (const [from, to] of location.saved || []) {
            if (from < end && to > start)
                addRange(saved, from, to);
        }
        CSS.highlights.set('saved', saved);
        if (location.match && location.offset !== undefined) {
            const match = new Highlight();
            addRange(match, location.offset, location.offset + location.match);
            CSS.highlights.set('result', match);
        }
    }
    let heading = '';
    for (const element of text.querySelectorAll('[data-folio-heading]')) {
        const rect = element.getClientRects()[0];
        if (rect && rect.left - left < stride)
            heading = element.getAttribute('data-folio-heading') || '';
    }
    // Measure only visible prose. Preserve DOM text and the offsets used by notes.
    const regions = [];
    if (location.focus) {
        let previous = null, group = -1;
        const width = window.innerWidth, height = window.innerHeight;
        for (const item of items) {
            if (item.start >= end)
                break;
            const node = item.node;
            if (!(node instanceof Text) || item.start + item.size <= start)
                continue;
            const parent = node.parentElement;
            const block = parent?.closest('p,li,blockquote,dd,dt');
            if (!block || parent?.closest('code,pre,table,figure,kbd,samp,svg'))
                continue;
            const from = Math.max(0, start - item.start);
            const part = node.data.slice(from, end - item.start);
            if (!part.trim())
                continue;
            const matches = location.focus === 'words' ? part.matchAll(/\S+/gu) : [{ index: 0, 0: part }];
            for (const match of matches) {
                const pos = from + match.index;
                range.setStart(node, pos);
                range.setEnd(node, pos + match[0].length);
                let added = false;
                for (const r of range.getClientRects()) {
                    if (r.right <= 0 || r.left >= width || r.width <= 0 || r.height <= 0)
                        continue;
                    if (!added && (previous !== block || location.focus === 'words'))
                        group++;
                    previous = block;
                    added = true;
                    regions.push([group, r.left / width, r.top / height, r.right / width, r.bottom / height]);
                }
            }
        }
    }
    return [current, count, start, end, heading, regions];
}
function selectionOffsets() {
    const root = document.getElementById('folio-text');
    const selection = window.getSelection();
    if (!root || !selection?.rangeCount || selection.isCollapsed)
        return null;
    const range = selection.getRangeAt(0);
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT);
    let length = 0, start = -1;
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        if (node === range.startContainer)
            start = length + range.startOffset;
        if (node === range.endContainer && start >= 0)
            return [start, length + range.endOffset];
        if (node instanceof Text)
            length += node.length;
        if (node.nodeName === 'IMG')
            length++;
    }
    return null;
}
