package everyui.compiler

/** The Roku runtime's part for the collections that change in place (scala.collection.mutable, java.util), their
  * builders, and iterators: swift/runtime/MutableRuntime.swift in BrightScript, function for function (see
  * `changingCall` in [[RokuEmitter]] for how each is kept). */
object RokuMutableCollections {
  val brs: String =
    """
      |' ── maps that change in place: an entry list (`_map`, `entries`), never the keyed assoc array an immutable map of
      |' String keys is, which would forget the order of a LinkedHashMap ──
      |' `same`: keys are compared by identity (java.util.IdentityHashMap); `moves`: what is read goes last (a
      |' java.util.LinkedHashMap by order of access); `_at`: the entries' places by their keys' written form, made where
      |' there are enough of them to be worth it
      |
      |function _mutMapOf(pairs as object) as object
      |    return _mutAddAll(_mapEmpty(), pairs)
      |end function
      |function _mutMapCopy(m as dynamic) as object
      |    if not _rtIsEntryMap(m) then return _mutMapOf(_mapToList(m))
      |    r = _mapEmpty()
      |    r.entries.Append(m.entries)
      |    return r
      |end function
      |function _mutIdentityMap() as object
      |    r = _mapEmpty()
      |    r.same = true
      |    return r
      |end function
      |function _mutAccessMap() as object
      |    r = _mapEmpty()
      |    r.moves = true
      |    return r
      |end function
      |' the place of an entry by its key, or -1
      |function _mutPlace(m as object, k as dynamic) as integer
      |    all = m.entries
      |    n = all.count()
      |    if m.same <> invalid
      |        for i = 0 to n - 1
      |            if RtIdentity(all[i].k, k) then return i
      |        end for
      |        return -1
      |    end if
      |    if n < 16
      |        for i = 0 to n - 1
      |            if _eq(all[i].k, k) then return i
      |        end for
      |        return -1
      |    end if
      |    if m._at = invalid
      |        index = {}
      |        index.SetModeCaseSensitive()
      |        m._at = index
      |        for i = 0 to n - 1
      |            _mutFile(m, all[i].k, i)
      |        end for
      |    end if
      |    found = m._at[_mapIndexKey(k)]
      |    if found = invalid then return -1
      |    for j = 0 to found.count() - 1
      |        if _eq(all[found[j]].k, k) then return found[j]
      |    end for
      |    return -1
      |end function
      |sub _mutFile(m as object, k as dynamic, i as integer)
      |    if m._at = invalid then return
      |    filed = _mapIndexKey(k)
      |    if m._at[filed] = invalid then m._at[filed] = []
      |    m._at[filed].push(i)
      |end sub
      |' an entry taken out: those after it move down one, so what was known of their places is let go of
      |sub _mutTakeAt(m as object, i as integer)
      |    m.entries.Delete(i)
      |    m._at = invalid
      |end sub
      |' the entry of a key, read, or invalid
      |function _mutRead(m as object, k as dynamic) as dynamic
      |    i = _mutPlace(m, k)
      |    if i < 0 then return invalid
      |    e = m.entries[i]
      |    if m.moves <> invalid
      |        _mutTakeAt(m, i)
      |        m.entries.push(e)
      |    end if
      |    return e
      |end function
      |function _mutGet(m as object, k as dynamic) as dynamic
      |    e = _mutRead(m, k)
      |    if e = invalid then return invalid
      |    return e.v
      |end function
      |function _mutApply(m as object, k as dynamic) as dynamic
      |    e = _mutRead(m, k)
      |    if e = invalid then RtThrow({ _cls: "NoSuchElementException", message: "key not found: " + _str(k) })
      |    return e.v
      |end function
      |function _mutHas(m as object, k as dynamic) as boolean
      |    return _mutPlace(m, k) >= 0
      |end function
      |function _mutGetOr(m as object, k as dynamic, d as dynamic) as dynamic
      |    e = _mutRead(m, k)
      |    if e = invalid then return d
      |    return e.v
      |end function
      |function _mutGetOrThunk(m as object, k as dynamic, d as dynamic) as dynamic
      |    e = _mutRead(m, k)
      |    if e = invalid then return RtForce(d)
      |    return e.v
      |end function
      |function _mutMapNone(m as dynamic) as boolean
      |    return _mapSize(m) = 0
      |end function
      |function _mutMapSome(m as dynamic) as boolean
      |    return _mapSize(m) > 0
      |end function
      |' m.put(k, v): what k had before, or None. An entry is never changed, only put in another's place: a map made from
      |' this one's entries keeps the ones it was made with
      |function _mutPut(m as object, k as dynamic, v as dynamic) as dynamic
      |    i = _mutPlace(m, k)
      |    if i < 0
      |        _mutFile(m, k, m.entries.count())
      |        m.entries.push({ k: k, v: v })
      |        return invalid
      |    end if
      |    old = m.entries[i]
      |    m.entries[i] = { k: old.k, v: v }
      |    if m.moves <> invalid then _mutRead(m, k)
      |    return old.v
      |end function
      |function _mutAddPair(m as object, p as object) as object
      |    _mutPut(m, p._1, p._2)
      |    return m
      |end function
      |function _mutAddAll(m as object, pairs as object) as object
      |    for i = 0 to pairs.count() - 1
      |        _mutPut(m, pairs[i]._1, pairs[i]._2)
      |    end for
      |    return m
      |end function
      |function _mutRemove(m as object, k as dynamic) as dynamic
      |    i = _mutPlace(m, k)
      |    if i < 0 then return invalid
      |    old = m.entries[i].v
      |    _mutTakeAt(m, i)
      |    return old
      |end function
      |function _mutLess(m as object, k as dynamic) as object
      |    _mutRemove(m, k)
      |    return m
      |end function
      |function _mutLessAll(m as object, ks as object) as object
      |    all = _mutCopy(ks)
      |    for i = 0 to all.count() - 1
      |        _mutRemove(m, all[i])
      |    end for
      |    return m
      |end function
      |function _mutClear(m as object) as dynamic
      |    m.entries = []
      |    m._at = invalid
      |    return invalid
      |end function
      |function _mutGetOrPut(m as object, k as dynamic, thunk as dynamic) as dynamic
      |    e = _mutRead(m, k)
      |    if e <> invalid then return e.v
      |    v = RtForce(thunk)
      |    _mutPut(m, k, v)
      |    return v
      |end function
      |' m.filterInPlace((k, v) => …) and m.mapValuesInPlace((k, v) => …)
      |function _mutKeep(m as object, cl as dynamic) as object
      |    all = m.entries
      |    kept = []
      |    for i = 0 to all.count() - 1
      |        if RtInvoke(cl, [all[i].k, all[i].v]) then kept.push(all[i])
      |    end for
      |    m.entries = kept
      |    m._at = invalid
      |    return m
      |end function
      |function _mutMapValues(m as object, cl as dynamic) as object
      |    all = m.entries
      |    made = []
      |    for i = 0 to all.count() - 1
      |        made.push({ k: all[i].k, v: RtInvoke(cl, [all[i].k, all[i].v]) })
      |    end for
      |    m.entries = made
      |    return m
      |end function
      |' m.updateWith(k)(f): what f makes of what k has (an Option), put, or k taken out where that is None
      |function _mutUpdateWith(m as object, k as dynamic, cl as dynamic) as dynamic
      |    v = RtInvoke(cl, [_mutGet(m, k)])
      |    if v = invalid
      |        _mutRemove(m, k)
      |    else
      |        _mutPut(m, k, v)
      |    end if
      |    return v
      |end function
      |
      |' ── sets that change in place: an array of distinct values ──
      |' (Java's set by identity holds objects, which _eq compares so)
      |
      |function _mutSetOf(xs as dynamic) as object
      |    return _mutSetAddAll([], xs)
      |end function
      |function _mutIdentitySet() as object
      |    return []
      |end function
      |function _mutPlaceOf(xs as object, x as dynamic) as integer
      |    for i = 0 to xs.count() - 1
      |        if _eq(xs[i], x) then return i
      |    end for
      |    return -1
      |end function
      |function _mutHasItem(s as object, x as dynamic) as boolean
      |    return _mutPlaceOf(s, x) >= 0
      |end function
      |function _mutAddNew(s as object, x as dynamic) as boolean
      |    if _mutPlaceOf(s, x) >= 0 then return false
      |    s.push(x)
      |    return true
      |end function
      |function _mutAdd(s as object, x as dynamic) as object
      |    _mutAddNew(s, x)
      |    return s
      |end function
      |function _mutSetAddAll(s as object, xs as dynamic) as object
      |    all = _rtItems(xs)
      |    n = all.count()
      |    for i = 0 to n - 1
      |        _mutAddNew(s, all[i])
      |    end for
      |    return s
      |end function
      |function _mutSetRemove(s as object, x as dynamic) as boolean
      |    i = _mutPlaceOf(s, x)
      |    if i < 0 then return false
      |    s.Delete(i)
      |    return true
      |end function
      |function _mutSetLess(s as object, x as dynamic) as object
      |    _mutSetRemove(s, x)
      |    return s
      |end function
      |function _mutSetLessAll(s as object, xs as dynamic) as object
      |    all = _mutCopy(xs)
      |    for i = 0 to all.count() - 1
      |        _mutSetRemove(s, all[i])
      |    end for
      |    return s
      |end function
      |function _mutSetUpdate(s as object, x as dynamic, yes as boolean) as dynamic
      |    if yes
      |        _mutAddNew(s, x)
      |    else
      |        _mutSetRemove(s, x)
      |    end if
      |    return invalid
      |end function
      |
      |' ── a sequence or a set alike ──
      |
      |function _mutCopy(xs as dynamic) as object
      |    r = []
      |    r.Append(_rtItems(xs))
      |    return r
      |end function
      |function _mutCount(xs as object) as integer
      |    return xs.count()
      |end function
      |function _mutNone(xs as object) as boolean
      |    return xs.count() = 0
      |end function
      |function _mutEmpty(xs as object) as dynamic
      |    xs.Clear()
      |    return invalid
      |end function
      |' what `xs` holds given up for `kept`, in the array it is, which others may name
      |function _mutRefill(xs as object, kept as object) as object
      |    xs.Clear()
      |    xs.Append(kept)
      |    return xs
      |end function
      |function _mutKeepItems(xs as object, cl as dynamic) as object
      |    return _mutRefill(xs, _arrFilter(_mutCopy(xs), cl))
      |end function
      |
      |' ── sequences ──
      |
      |sub _mutOutside(i as integer, n as integer)
      |    RtThrow({ _cls: "IndexOutOfBoundsException", message: _str(i) + " is out of bounds (min 0, max " + _str(n - 1) + ")" })
      |end sub
      |function _mutPush(xs as object, x as dynamic) as object
      |    xs.push(x)
      |    return xs
      |end function
      |function _mutPushAll(xs as object, ys as dynamic) as object
      |    xs.Append(_mutCopy(ys))
      |    return xs
      |end function
      |' stack.pushAll(ys): the last of them on top
      |function _mutPushFront(xs as object, ys as dynamic) as object
      |    all = _mutCopy(ys)
      |    for i = 0 to all.count() - 1
      |        xs.Unshift(all[i])
      |    end for
      |    return xs
      |end function
      |function _mutInsert(xs as object, i as integer, x as dynamic) as object
      |    if i = 0
      |        xs.Unshift(x)
      |        return xs
      |    end if
      |    return _mutInsertAll(xs, i, [x])
      |end function
      |function _mutInsertAll(xs as object, i as integer, ys as dynamic) as object
      |    n = xs.count()
      |    if i < 0 or i > n then _mutOutside(i, n)
      |    r = []
      |    for j = 0 to i - 1
      |        r.push(xs[j])
      |    end for
      |    r.Append(_rtItems(ys))
      |    for j = i to n - 1
      |        r.push(xs[j])
      |    end for
      |    return _mutRefill(xs, r)
      |end function
      |function _mutSetAt(xs as object, i as integer, x as dynamic) as dynamic
      |    if i < 0 or i >= xs.count() then _mutOutside(i, xs.count())
      |    xs[i] = x
      |    return invalid
      |end function
      |function _mutRemoveAt(xs as object, i as integer) as dynamic
      |    if i < 0 or i >= xs.count() then _mutOutside(i, xs.count())
      |    x = xs[i]
      |    xs.Delete(i)
      |    return x
      |end function
      |function _mutRemoveMany(xs as object, i as integer, n as integer) as dynamic
      |    if n < 0 then RtThrow({ _cls: "IllegalArgumentException", message: "removing negative number of elements: " + _str(n) })
      |    if n = 0 then return invalid
      |    if i < 0 or i + n > xs.count() then _mutOutside(i, xs.count())
      |    r = []
      |    for j = 0 to xs.count() - 1
      |        if j < i or j >= i + n then r.push(xs[j])
      |    end for
      |    _mutRefill(xs, r)
      |    return invalid
      |end function
      |function _mutTrim(xs as object, front as integer, back as integer) as object
      |    r = []
      |    if front < 0 then front = 0
      |    if back < 0 then back = 0
      |    for j = front to xs.count() - back - 1
      |        r.push(xs[j])
      |    end for
      |    return _mutRefill(xs, r)
      |end function
      |function _mutLessItem(xs as object, x as dynamic) as object
      |    i = _mutPlaceOf(xs, x)
      |    if i >= 0 then xs.Delete(i)
      |    return xs
      |end function
      |function _mutLessItems(xs as object, ys as dynamic) as object
      |    all = _mutCopy(ys)
      |    for i = 0 to all.count() - 1
      |        _mutLessItem(xs, all[i])
      |    end for
      |    return xs
      |end function
      |sub _mutNotEmpty(xs as object)
      |    if xs.count() = 0 then RtThrow({ _cls: "NoSuchElementException", message: "empty collection" })
      |end sub
      |function _mutShift(xs as object) as dynamic
      |    _mutNotEmpty(xs)
      |    return xs.Shift()
      |end function
      |function _mutShiftOpt(xs as object) as dynamic
      |    if xs.count() = 0 then return invalid
      |    return xs.Shift()
      |end function
      |function _mutPopLast(xs as object) as dynamic
      |    _mutNotEmpty(xs)
      |    return xs.Pop()
      |end function
      |function _mutPopLastOpt(xs as object) as dynamic
      |    if xs.count() = 0 then return invalid
      |    return xs.Pop()
      |end function
      |function _mutTop(xs as object) as dynamic
      |    _mutNotEmpty(xs)
      |    return xs[0]
      |end function
      |function _mutMapInPlace(xs as object, cl as dynamic) as object
      |    return _mutRefill(xs, _arrMap(_mutCopy(xs), cl))
      |end function
      |
      |' ── java.util.BitSet: an array of truths ──
      |
      |function _bitGet(b as object, i as integer) as boolean
      |    if i >= b.count() then return false
      |    return b[i]
      |end function
      |function _bitPut(b as object, i as integer, yes as boolean) as dynamic
      |    while b.count() <= i
      |        b.push(false)
      |    end while
      |    b[i] = yes
      |    return invalid
      |end function
      |function _bitNextClear(b as object, i as integer) as integer
      |    while _bitGet(b, i)
      |        i = i + 1
      |    end while
      |    return i
      |end function
      |function _bitNextSet(b as object, i as integer) as integer
      |    for at = i to b.count() - 1
      |        if b[at] then return at
      |    end for
      |    return -1
      |end function
      |function _bitsSet(b as object) as integer
      |    n = 0
      |    for at = 0 to b.count() - 1
      |        if b[at] then n = n + 1
      |    end for
      |    return n
      |end function
      |
      |' p.productIterator's: a case class's fields, a tuple's parts
      |function _productItems(p as dynamic) as object
      |    r = []
      |    if _rtKind(p) <> "aa" then return r
      |    if p._fields <> invalid
      |        for each f in p._fields
      |            r.push(p[f])
      |        end for
      |        return r
      |    end if
      |    n = 1
      |    while p.DoesExist("_" + _str(n))
      |        r.push(p["_" + _str(n)])
      |        n = n + 1
      |    end while
      |    return r
      |end function
      |
      |' ── iterators: worked out as they are read ──
      |' `{ _cls: "Iterator", pull, … }`: `pull` is handed the iterator, and answers with its next in an array of its own (which
      |' may hold None, invalid here), or with invalid once there is none; `ahead` is what `hasNext` has read already
      |
      |function _iterMade(pull as dynamic, parts as object) as object
      |    parts._cls = "Iterator"
      |    parts.pull = pull
      |    parts.over = false
      |    parts.ahead = invalid
      |    return parts
      |end function
      |function _rtIsIter(x as dynamic) as boolean
      |    if _rtKind(x) <> "aa" then return false
      |    return x.DoesExist("pull") and x.DoesExist("ahead")
      |end function
      |' x as an iterator: itself where it is one, else over what it holds. An object of the program's with an `iterator` of its
      |' own (`new Iterable[A] { def iterator = … }`) is asked for it
      |function _iterOf(x as dynamic) as object
      |    if _rtIsIter(x) then return x
      |    if _rtKind(x) = "aa"
      |        own = _rtSlot(x, "iterator")
      |        if _rtKind(own) = "fn" then return _iterOf(own(x))
      |        x = _mapToList(x)
      |    end if
      |    return _iterMade(_itItemsPull, { xs: _rtItems(x), at: 0 })
      |end function
      |function _itItemsPull(it as object) as dynamic
      |    if it.at >= it.xs.count() then return invalid
      |    it.at = it.at + 1
      |    return [it.xs[it.at - 1]]
      |end function
      |function _iterPull(it as object) as dynamic
      |    r = it.ahead
      |    if r <> invalid
      |        it.ahead = invalid
      |        return r
      |    end if
      |    if it.over then return invalid
      |    f = it.pull
      |    r = f(it)
      |    if r = invalid then it.over = true
      |    return r
      |end function
      |' All that is left of an iterator, or a collection's items
      |function _iterList(x as dynamic) as object
      |    if type(x) = "roArray" then return x
      |    it = _iterOf(x)
      |    r = []
      |    got = _iterPull(it)
      |    while got <> invalid
      |        r.push(got[0])
      |        got = _iterPull(it)
      |    end while
      |    return r
      |end function
      |' (an array where the program has an iterator is its items still to come: what is read of it is taken from it)
      |function _iterHasNext(it as object) as boolean
      |    if type(it) = "roArray" then return it.count() > 0
      |    if it.ahead <> invalid then return true
      |    it.ahead = _iterPull(it)
      |    return it.ahead <> invalid
      |end function
      |function _iterIsEmpty(it as object) as boolean
      |    return not _iterHasNext(it)
      |end function
      |function _iterNext(it as object) as dynamic
      |    if not _iterHasNext(it) then RtThrow({ _cls: "NoSuchElementException", message: "next on empty iterator" })
      |    if type(it) = "roArray" then return it.Shift()
      |    got = _iterPull(it)
      |    if it.owner <> invalid then it.last = got[0]
      |    return got[0]
      |end function
      |function _iterNextOpt(it as object) as dynamic
      |    if not _iterHasNext(it) then return invalid
      |    return _iterNext(it)
      |end function
      |' a buffered iterator's head and headOption: its next, left where it is
      |function _iterHead(it as object) as dynamic
      |    if not _iterHasNext(it) then RtThrow({ _cls: "NoSuchElementException", message: "head of empty iterator" })
      |    if type(it) = "roArray" then return it[0]
      |    return it.ahead[0]
      |end function
      |function _iterHeadOpt(it as object) as dynamic
      |    if not _iterHasNext(it) then return invalid
      |    return _iterHead(it)
      |end function
      |' Java's, whose remove() takes the last item read out of the collection it goes over
      |function _itOwned(owner as object, items as object, byEntry as boolean) as object
      |    it = _iterOf(_mutCopy(items))
      |    it.owner = owner
      |    it.byEntry = byEntry
      |    return it
      |end function
      |function _mutEntryIter(m as object) as object
      |    return _itOwned(m, m.entries, true)
      |end function
      |function _mutKeyIter(m as object) as object
      |    return _itOwned(m, _mapKeys(m), false)
      |end function
      |function _mutItemIter(s as object) as object
      |    return _itOwned(s, s, false)
      |end function
      |function _mutEntryKey(e as object) as dynamic
      |    return e.k
      |end function
      |function _mutEntryValue(e as object) as dynamic
      |    return e.v
      |end function
      |function _iterRemove(it as object) as dynamic
      |    if type(it.owner) = "roArray"
      |        _mutSetRemove(it.owner, it.last)
      |    else if it.byEntry
      |        _mutRemove(it.owner, it.last.k)
      |    else
      |        _mutRemove(it.owner, it.last)
      |    end if
      |    return invalid
      |end function
      |
      |' what Scala makes one of
      |function _iterIterate(z as dynamic, f as dynamic) as object
      |    return _iterMade(_itIteratePull, { x: z, f: f, begun: false })
      |end function
      |function _itIteratePull(it as object) as dynamic
      |    if it.begun then it.x = RtInvoke(it.f, [it.x])
      |    it.begun = true
      |    return [it.x]
      |end function
      |function _iterContinually(thunk as dynamic) as object
      |    return _iterMade(_itContinuallyPull, { thunk: thunk })
      |end function
      |function _itContinuallyPull(it as object) as dynamic
      |    return [RtForce(it.thunk)]
      |end function
      |function _iterFrom(n as dynamic, by as dynamic) as object
      |    return _iterMade(_itFromPull, { at: n, by: by })
      |end function
      |function _itFromPull(it as object) as dynamic
      |    x = it.at
      |    it.at = x + it.by
      |    return [x]
      |end function
      |function _iterRange(a as dynamic, b as dynamic, by as dynamic) as object
      |    return _iterMade(_itRangePull, { at: a, by: by, bound: b })
      |end function
      |function _itRangePull(it as object) as dynamic
      |    if it.by > 0 and it.at >= it.bound then return invalid
      |    if it.by < 0 and it.at <= it.bound then return invalid
      |    return _itFromPull(it)
      |end function
      |function _iterFill(n as integer, thunk as dynamic) as object
      |    return _iterMade(_itFillPull, { more: n, thunk: thunk })
      |end function
      |function _itFillPull(it as object) as dynamic
      |    if it.more <= 0 then return invalid
      |    it.more = it.more - 1
      |    return [RtForce(it.thunk)]
      |end function
      |function _iterTabulate(n as integer, f as dynamic) as object
      |    return _iterMap(_iterRange(0, n, 1), f)
      |end function
      |
      |' what makes one of another
      |function _iterMap(it as object, f as dynamic) as object
      |    return _iterMade(_itMapPull, { src: _iterOf(it), f: f })
      |end function
      |function _itMapPull(it as object) as dynamic
      |    got = _iterPull(it.src)
      |    if got = invalid then return invalid
      |    return [RtInvoke(it.f, got)]
      |end function
      |' `opts`: the function answers with an Option, whose value is an item of its own even where it is a collection
      |function _iterFlatMap(it as object, f as dynamic, opts as boolean) as object
      |    return _iterMade(_itFlatMapPull, { src: _iterOf(it), f: f, opts: opts, inner: invalid })
      |end function
      |function _itFlatMapPull(it as object) as dynamic
      |    while true
      |        if it.inner <> invalid
      |            got = _iterPull(it.inner)
      |            if got <> invalid then return got
      |            it.inner = invalid
      |        end if
      |        got = _iterPull(it.src)
      |        if got = invalid then return invalid
      |        made = RtInvoke(it.f, got)
      |        if made <> invalid
      |            if it.opts then return [made]
      |            if type(made) = "roArray" or _rtIsIter(made) or _rtIsEntryMap(made)
      |                it.inner = _iterOf(made)
      |            else
      |                return [made]
      |            end if
      |        end if
      |    end while
      |    return invalid
      |end function
      |function _iterFilter(it as object, f as dynamic) as object
      |    return _iterMade(_itFilterPull, { src: _iterOf(it), f: f, keeping: true })
      |end function
      |function _iterFilterNot(it as object, f as dynamic) as object
      |    return _iterMade(_itFilterPull, { src: _iterOf(it), f: f, keeping: false })
      |end function
      |function _itFilterPull(it as object) as dynamic
      |    got = _iterPull(it.src)
      |    while got <> invalid
      |        if RtInvoke(it.f, got) = it.keeping then return got
      |        got = _iterPull(it.src)
      |    end while
      |    return invalid
      |end function
      |' it.collect { case … } (_collectCases says how an item none of the cases takes is known), and of a partial function that
      |' is a value
      |function _iterCollectCases(it as object, pf as object) as object
      |    return _iterMade(_itCollectCasesPull, { src: _iterOf(it), pf: pf })
      |end function
      |function _itCollectCasesPull(it as object) as dynamic
      |    pf = it.pf
      |    pf._miss = false
      |    got = _iterPull(it.src)
      |    while got <> invalid
      |        made = pf.fn(pf, got)
      |        if not pf._miss then return [made]
      |        pf._miss = false
      |        got = _iterPull(it.src)
      |    end while
      |    return invalid
      |end function
      |function _iterCollect(it as object, pf as dynamic) as object
      |    return _iterMade(_itCollectPull, { src: _iterOf(it), pf: pf })
      |end function
      |function _itCollectPull(it as object) as dynamic
      |    got = _iterPull(it.src)
      |    while got <> invalid
      |        taken = false
      |        try
      |            made = RtInvoke(it.pf, got)
      |            taken = true
      |        catch e
      |            if e._cls <> "MatchError" then RtThrow(e)
      |        end try
      |        if taken then return [made]
      |        got = _iterPull(it.src)
      |    end while
      |    return invalid
      |end function
      |function _iterTake(it as object, n as integer) as object
      |    return _iterMade(_itTakePull, { src: _iterOf(it), more: n })
      |end function
      |function _itTakePull(it as object) as dynamic
      |    if it.more <= 0 then return invalid
      |    it.more = it.more - 1
      |    return _iterPull(it.src)
      |end function
      |function _iterDrop(it as object, n as integer) as object
      |    return _iterMade(_itDropPull, { src: _iterOf(it), more: n })
      |end function
      |function _itDropPull(it as object) as dynamic
      |    while it.more > 0
      |        it.more = it.more - 1
      |        if _iterPull(it.src) = invalid then return invalid
      |    end while
      |    return _iterPull(it.src)
      |end function
      |function _iterSlice(it as object, a as integer, b as integer) as object
      |    if a < 0 then a = 0
      |    return _iterTake(_iterDrop(it, a), b - a)
      |end function
      |function _iterTakeWhile(it as object, f as dynamic) as object
      |    return _iterMade(_itTakeWhilePull, { src: _iterOf(it), f: f })
      |end function
      |function _itTakeWhilePull(it as object) as dynamic
      |    got = _iterPull(it.src)
      |    if got = invalid then return invalid
      |    if RtInvoke(it.f, got) then return got
      |    return invalid
      |end function
      |function _iterDropWhile(it as object, f as dynamic) as object
      |    return _iterMade(_itDropWhilePull, { src: _iterOf(it), f: f, dropping: true })
      |end function
      |function _itDropWhilePull(it as object) as dynamic
      |    got = _iterPull(it.src)
      |    while it.dropping and got <> invalid
      |        if RtInvoke(it.f, got)
      |            got = _iterPull(it.src)
      |        else
      |            it.dropping = false
      |        end if
      |    end while
      |    return got
      |end function
      |function _iterZip(a as object, b as object) as object
      |    return _iterMade(_itZipPull, { a: _iterOf(a), b: _iterOf(b) })
      |end function
      |function _itZipPull(it as object) as dynamic
      |    if not _iterHasNext(it.a) then return invalid
      |    if not _iterHasNext(it.b) then return invalid
      |    x = _iterPull(it.a)
      |    y = _iterPull(it.b)
      |    return [Tuple2(x[0], y[0])]
      |end function
      |function _iterZipWithIndex(it as object) as object
      |    return _iterZip(it, _iterFrom(0, 1))
      |end function
      |' a ++ b, b not worked out before a is at its end
      |function _iterConcat(it as object, thunk as dynamic) as object
      |    return _iterMade(_itConcatPull, { src: _iterOf(it), thunk: thunk, rest: invalid })
      |end function
      |function _itConcatPull(it as object) as dynamic
      |    if it.rest = invalid
      |        got = _iterPull(it.src)
      |        if got <> invalid then return got
      |        it.rest = _iterOf(RtForce(it.thunk))
      |    end if
      |    return _iterPull(it.rest)
      |end function
      |function _iterScanLeft(it as object, z as dynamic, op as dynamic) as object
      |    return _iterMade(_itScanLeftPull, { src: _iterOf(it), x: z, op: op, begun: false })
      |end function
      |function _itScanLeftPull(it as object) as dynamic
      |    if it.begun
      |        got = _iterPull(it.src)
      |        if got = invalid then return invalid
      |        it.x = RtInvoke(it.op, [it.x, got[0]])
      |    end if
      |    it.begun = true
      |    return [it.x]
      |end function
      |' it.distinct (f invalid) and it.distinctBy(f)
      |function _iterDistinct(it as object, f as dynamic) as object
      |    return _iterMade(_itDistinctPull, { src: _iterOf(it), f: f, seen: [] })
      |end function
      |function _itDistinctPull(it as object) as dynamic
      |    got = _iterPull(it.src)
      |    while got <> invalid
      |        by = got[0]
      |        if it.f <> invalid then by = RtInvoke(it.f, got)
      |        if _mutAddNew(it.seen, by) then return got
      |        got = _iterPull(it.src)
      |    end while
      |    return invalid
      |end function
      |function _iterTap(it as object, f as dynamic) as object
      |    return _iterMade(_itTapPull, { src: _iterOf(it), f: f })
      |end function
      |function _itTapPull(it as object) as dynamic
      |    got = _iterPull(it.src)
      |    if got <> invalid then RtInvoke(it.f, got)
      |    return got
      |end function
      |
      |' what reads one only as far as it has to
      |function _iterForeach(x as dynamic, f as dynamic) as dynamic
      |    it = _iterOf(x)
      |    got = _iterPull(it)
      |    while got <> invalid
      |        RtInvoke(f, got)
      |        got = _iterPull(it)
      |    end while
      |    return invalid
      |end function
      |' the first that `f` answers `answer` of, `x` in an array of its own, with how many were read before it: `[x, i]`
      |function _itFirst(x as dynamic, f as dynamic, answer as boolean) as dynamic
      |    it = _iterOf(x)
      |    i = 0
      |    got = _iterPull(it)
      |    while got <> invalid
      |        if RtInvoke(f, got) = answer then return [got[0], i]
      |        i = i + 1
      |        got = _iterPull(it)
      |    end while
      |    return invalid
      |end function
      |function _iterFind(x as dynamic, f as dynamic) as dynamic
      |    found = _itFirst(x, f, true)
      |    if found = invalid then return invalid
      |    return found[0]
      |end function
      |function _iterIndexWhere(x as dynamic, f as dynamic) as integer
      |    found = _itFirst(x, f, true)
      |    if found = invalid then return -1
      |    return found[1]
      |end function
      |function _iterExists(x as dynamic, f as dynamic) as boolean
      |    return _itFirst(x, f, true) <> invalid
      |end function
      |function _iterForall(x as dynamic, f as dynamic) as boolean
      |    return _itFirst(x, f, false) = invalid
      |end function
      |function _iterContains(x as dynamic, y as dynamic) as boolean
      |    it = _iterOf(x)
      |    got = _iterPull(it)
      |    while got <> invalid
      |        if _eq(got[0], y) then return true
      |        got = _iterPull(it)
      |    end while
      |    return false
      |end function
      |""".stripMargin
}
