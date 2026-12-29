package dev.shisui.ledger

import java.util.TreeMap
import kotlin.math.abs

enum class ResultTag(val label: String) {
    BOOKED("已记账"), REPEAT("重复通知"), PAIRED("已合并"), REVIEW("待确认")
}
data class Capture(val ledger: Ledger, val tag: ResultTag, val receiptId: String)

private fun Entry.sameIdentity(other: Entry) = id == other.id ||
    (event.isNotEmpty() && event == other.event) ||
    (trade.isNotEmpty() && trade == other.trade && kind == other.kind && amount == other.amount)
private const val NEAR_NOTICE="与另一条收支相近，可能是同一笔"
private val Entry.bank get()=bankName(source) ?: bankName(via)
private val Entry.customReceipt get()=automatic && source!=MANUAL && source !in bySourceName
private val Entry.cardFeed get()=source==UNION && rail==CARD_RAIL
private val Entry.wallet get()=if(cardFeed)null else source.takeIf { it in walletSources }
    ?: via.takeIf { it in walletSources } ?: rail.takeIf { it in walletSources }
private fun Entry.sharedOrder(other:Entry)=orderKey.isNotBlank() && orderKey==other.orderKey

private fun Entry.isCounterpart(other: Entry): Boolean {
    if (source == other.source || kind != other.kind || amount != other.amount || amount == 0L) return false
    if (orderKey.isNotBlank() && other.orderKey.isNotBlank() && orderKey!=other.orderKey) return false
    if (abs(at-other.at) > (if(sharedOrder(other))86_400_000L else 120_000L))return false
    if (bank!=null && other.bank!=null && bank!=other.bank) return false
    val sameTransitProvider=(source=="小米智能卡" && other.source=="小米钱包" || source=="小米钱包" && other.source=="小米智能卡")
    if(wallet!=null && other.wallet!=null && wallet!=other.wallet && !sameTransitProvider)return false
    if (!sharedOrder(other) && who.isNotEmpty() && other.who.isNotEmpty() && who != other.who &&
        !who.contains(other.who) && !other.who.contains(who) && who !in walletSources && other.who !in walletSources) return false
    // A user-added app can mirror a debit or refund on a bank or wallet.
    // The nearby amount is enough for review, never for an automatic merge.
    if(customReceipt || other.customReceipt) {
        val partner=if(customReceipt)other else this
        return partner.automatic && (partner.source in bankSources || partner.source in walletSources)
    }
    if (source in orderSources || other.source in orderSources) {
        val partner=if(source in orderSources)other.source else source
        return partner in walletSources || partner in bankSources
    }
    if (source in merchantSources || other.source in merchantSources) {
        val partner=if(source in merchantSources)other.source else source
        return partner in walletSources || partner in bankSources
    }
    // A UnionPay card alert can be a mirror of a WeChat or Alipay debit.
    // A missing bank/merchant/reference only permits review, never a blind merge.
    if(source in walletSources && other.source in walletSources)return cardFeed || other.cardFeed ||
        sameTransitProvider
    return (source in walletSources && other.source in bankSources) ||
        (other.source in walletSources && source in bankSources) ||
        (source in bankSources && other.source in bankSources &&
            (source == SMS || other.source == SMS || bank==other.bank))
}
private fun Entry.corroborates(other:Entry):Boolean {
    if(sharedOrder(other))return true
    if(customReceipt || other.customReceipt)return false
    return via==other.source || other.via==source ||
        rail==other.source || other.rail==source || (bank!=null && bank==other.bank) ||
        (who.isNotBlank() && who==other.who)
}

private fun Ledger.matches(entry:Entry):List<Entry> {
    val candidates=posted.filter { root->
        entry.isCounterpart(root) && evidence[root.id].orEmpty().all { entry.isCounterpart(it) }
    }
    if(candidates.size<2 || entry.orderKey.isEmpty())return candidates
    // An explicit merchant order outranks a nearby purchase with no reference.
    return candidates.filter { root->
        entry.sharedOrder(root) || evidence[root.id].orEmpty().any { entry.sharedOrder(it) }
    }.ifEmpty { candidates }
}
private fun Ledger.isConfirmedBy(entry:Entry,root:Entry)=
    entry.corroborates(root) || evidence[root.id].orEmpty().any { entry.corroborates(it) }

/**
 * The order, SMS and card may all arrive before the wallet explains their relationship.
 * A late confirmation can resolve multiple receipts, provided each has just one possible
 * group. Conflicting peers (in particular two messages from one sender) remain for review.
 * Only untouched automatic warnings can move. User changes and deletions win.
 */
private fun Ledger.resolveReceipts(rootId:String):Ledger {
    val root=byId.getValue(rootId)
    val possible=pending.filter { p->
        p.review==NEAR_NOTICE && p.modified==p.at && p.automatic && !p.distinct &&
            p.isCounterpart(root) && evidence[p.id].isNullOrEmpty() &&
            evidence[rootId].orEmpty().all { p.isCounterpart(it) }
    }
    if(possible.isEmpty())return this
    val candidates=possible.filter { p->
        possible.all { it.id==p.id || p.isCounterpart(it) } &&
            matches(p).singleOrNull()?.id==rootId
    }
    var current=root
    val known=mutableListOf(root)
    known+=evidence[rootId].orEmpty()
    val resolved=mutableListOf<Entry>()
    // Every pass must add new evidence or stop, so the result is independent of delivery order.
    while(true) {
        val batch=candidates.filter { p->
            resolved.none { it.id==p.id } && known.any { p.corroborates(it) }
        }
        if(batch.isEmpty())break
        for (p in batch) {
            if(current.modified==current.at)current=current.copy(who=current.who.ifBlank { p.who },
                category=if(current.category=="其他")p.category else current.category)
            resolved+=p.copy(parent=rootId,review="")
            known+=p
        }
    }
    return if(resolved.isEmpty())this else change(current,*resolved.toTypedArray())
}

private val groupedSmsTag=Regex("""(\|com\.android\.messaging:sms:):\d+(?=\|)""")

/** v1.2.1 hashed the displayed merchant into the event, and the Android
 * grouping key into SMS events. Reproduce those exact digests from the new
 * callback only. Never infer an old match by date, price or merchant alone. */
private fun Notice.previousBankEvents(row:Entry):Set<String> {
    if(source !in bankSources || issued<=0L || body.isBlank())return emptySet()
    val raw=(title.normalized()+" "+BankReceipts.joinWrappedWords(body.normalized())).trim()
    val single=if(source==SMS)groupedSmsTag.replace(key) { it.groupValues[1] } else key
    val names=setOf(row.who,"",PaymentParser.previousMerchant(raw))
    return buildSet {
        for(oldKey in setOf(key,single))for(name in names) {
            val candidate=digest(listOf(source,oldKey,issued,row.kind.name,row.amount.takeIf { it>0 },name,raw).joinToString("|"))
            if(candidate!=row.event)add(candidate)
        }
    }
}

/** Some apps update a short notification in place. An exact reference lets a later,
 * complete receipt fill its own placeholder without guessing from the time or amount. */
fun Ledger.capture(notice: Notice): Capture? = capture(notice,null)

internal fun Ledger.capture(notice:Notice,previousIssue:Long?):Capture? {
    val fresh=PaymentParser.parse(notice,profile) ?: return null
    val previousEvents=if(entries.isEmpty())emptySet() else notice.previousBankEvents(fresh)
    if(previousEvents.isNotEmpty())entries.firstOrNull { it.event in previousEvents }?.let {
        return Capture(this,ResultTag.REPEAT,it.id)
    }
    if(fresh.trade.isEmpty()) return record(fresh)
    val scope=notice.bankScope(fresh.via)
    val blankRef=notice.postedReference(scope)
    val namedRef=if(fresh.who.isBlank())blankRef else notice.postedReference(fresh.who+scope)
    // 1.2.0 could treat 快捷 as part of the channel name. Reposts across
    // an upgrade still refer to the same receipt. Do not rewrite an old row.
    val legacyRef=if(fresh.source in bankSources && fresh.who.isBlank() &&
        "财付通快捷支付" in BankReceipts.joinWrappedWords(notice.body.normalized()))
        notice.postedReference("财付通快捷") else ""
    val deliveries=entries.asSequence().filter { old->
        old.automatic && old.source==fresh.source && old.kind==fresh.kind &&
            old.trade.isNotBlank() && old.at<=fresh.at && fresh.at-old.at<=120_000L &&
            (old.source!=SMS || old.via==fresh.via) &&
            (old.trade==fresh.trade || old.trade==blankRef || old.trade==namedRef || old.trade==legacyRef ||
                (old.deliveryKey.isNotBlank() && old.deliveryKey==blankRef && fresh.trade==namedRef)) &&
            (old.amount==0L || fresh.amount==0L || old.amount==fresh.amount) &&
            (old.who.isBlank() || fresh.who.isBlank() || old.who==fresh.who)
    }.take(2).toList()
    if(deliveries.size>1) {
        // Two numbered transactions can reuse an Android notification slot.
        // A later, shortened message cannot identify either of them.
        return record(fresh.copy(review="同一通知对应多笔交易，请核对"))
    }
    val prior=deliveries.singleOrNull()
    if(prior==null) {
        // Some apps rebuild the same live notification with a new "when".
        // Without an order ID even an identical update could be a second
        // payment. Keep it for confirmation, never discard it or count twice.
        if(previousIssue!=null && fresh.trade==namedRef && fresh.amount>0 && fresh.review.isEmpty()) {
            val earlier=PaymentParser.parse(notice.copy(issued=previousIssue),profile)
            if(earlier!=null && entries.any { it.automatic && it.event==earlier.event })
                return record(fresh.copy(review="同一条通知多次更新，请核对是否为另一笔"))
        }
        // Only an explicit reference can contradict a previous amount. Updating
        // a reusable Android slot with another price is normal for bank apps.
        if(fresh.amount>0 && fresh.trade!=namedRef && entries.any {
            it.automatic && it.trade==fresh.trade && it.kind==fresh.kind && it.amount>0 && it.amount!=fresh.amount
        }) return record(fresh.copy(review="同一交易编号的金额不一致，请核对"))
        return record(fresh)
    }
    if(!prior.active || prior.modified!=prior.at || prior.distinct || prior.parent.isNotEmpty() || fresh.amount==0L ||
        (prior.trade==legacyRef && prior.amount>0))
        return Capture(this,ResultTag.REPEAT,prior.id)
    val who=prior.who.ifBlank { fresh.who }
    val category=if(prior.category=="其他")fresh.category else prior.category
    val via=prior.via.ifBlank { fresh.via }
    if(prior.amount>0) {
        val orderRef=if(fresh.trade!=namedRef)fresh.trade else prior.trade
        val improved=prior.copy(who=who,category=category,via=via,trade=orderRef,
            rail=prior.rail.ifBlank { fresh.rail },deliveryKey=prior.deliveryKey.ifBlank { fresh.deliveryKey },
            orderKey=prior.orderKey.ifBlank { fresh.orderKey })
        if(prior==improved)return Capture(this,ResultTag.REPEAT,prior.id)
        val changed=change(improved)
        // An expanded notice can add the missing bank or merchant on either
        // side of a pending pair. Resolve only the same unambiguous candidates
        // as an independently arriving receipt, preserving edits and splits.
        val rootId=when {
            improved.posted -> improved.id
            improved.review==NEAR_NOTICE -> changed.matches(improved).singleOrNull()?.id
            else -> null
        }
        val updated=rootId?.let { changed.resolveReceipts(it) } ?: changed
        return Capture(updated,if(updated===changed)ResultTag.REPEAT else ResultTag.PAIRED,prior.id)
    }
    if(prior.review.isBlank() || !evidence[prior.id].isNullOrEmpty() ||
        entries.any { it.id!=prior.id && it.sameIdentity(fresh) }) return record(fresh)
    // Re-run bank / wallet pairing with the newly known amount and preserve the original ID.
    return copy(entries=entries-prior).record(fresh.copy(id=prior.id,at=prior.at,modified=prior.at,
        who=who,category=category,via=via))
}

fun Ledger.record(entry: Entry): Capture {
    entry.checkValid()
    entries.firstOrNull { it.sameIdentity(entry) }?.let { return Capture(this,ResultTag.REPEAT,it.id) }
    if (entry.review.isNotEmpty()) return Capture(change(entry),ResultTag.REVIEW,entry.id)
    // Store and wallet reference the same order but may report pre- and
    // post-discount prices. Never count both or silently replace either one.
    if(entry.orderKey.isNotEmpty() && entries.any {
            it.active && it.automatic && it.kind==entry.kind && it.amount>0 && it.amount!=entry.amount &&
                entry.sharedOrder(it) && abs(entry.at-it.at)<=86_400_000L
        })return Capture(change(entry.copy(review="同一订单出现不同金额，请核对")),ResultTag.REVIEW,entry.id)
    val candidates = matches(entry)
    val match = candidates.singleOrNull()
    if (match!=null && isConfirmedBy(entry,match)) {
        // Retain the original receipts. A user can split a group even after backup and migration.
        val child = entry.copy(parent=match.id)
        val primary = if (match.modified == match.at) {
            match.copy(who=match.who.ifBlank { entry.who }, category=if (match.category=="其他") entry.category else match.category)
        } else match
        return Capture(change(primary,child).resolveReceipts(primary.id),ResultTag.PAIRED,child.id)
    }
    if (candidates.isNotEmpty() || (entry.kind==Kind.REFUND && similarRefund(entry,manualOnly=true)!=null) || entries.any {
            it.posted && !it.automatic && it.kind == entry.kind && it.amount == entry.amount &&
                abs(it.at-entry.at) <= 60_000 && (it.who.isEmpty() || entry.who.isEmpty() || entry.who==it.who)
        }) return Capture(change(entry.copy(review=NEAR_NOTICE)),ResultTag.REVIEW,entry.id)
    return Capture(change(entry),ResultTag.BOOKED,entry.id)
}

data class MergePlan(
    val result: Ledger, val added: Int, val ignored: Int, val conflicts: List<Pair<Entry,Entry>>,
    val toReview: Int
)

/** Summarise a conflict even if the changed fields are not visible in the two compact rows. */
fun Entry.differences(other:Entry) = buildList {
    if(kind!=other.kind) add("收支类型")
    if(amount!=other.amount) add("金额")
    if(category!=other.category) add("分类")
    if(who!=other.who) add("商户或对方")
    if(memo!=other.memo) add("备注")
    if(at!=other.at) add("时间")
    if(source!=other.source || via!=other.via || rail!=other.rail) add("来源")
    if(account!=other.account) add("记入账户")
    if(deleted!=other.deleted) add("删除状态")
    if(review!=other.review || distinct!=other.distinct) add("确认状态")
    if(parent!=other.parent || event!=other.event || trade!=other.trade ||
        deliveryKey!=other.deliveryKey || orderKey!=other.orderKey) add("通知关联")
}

/**
 * IDs are permanent, including after an edit or soft delete. Merge is additive:
 * it never overwrites a local version. A true replace is a separate operation.
 */
fun Ledger.planMerge(incoming: Ledger): MergePlan {
    incoming.checkValid()
    val combined = entries.associateByTo(LinkedHashMap()) { it.id }
    val events = HashMap<String,Entry>()
    val references = HashMap<Triple<String,Kind,Long>,Entry>()
    val timeline = TreeMap<Long,MutableList<Entry>>()
    val localOrders=HashMap<String,MutableList<Entry>>()
    fun index(e: Entry, local: Boolean) {
        if (e.event.isNotEmpty()) events[e.event] = e
        if (e.trade.isNotEmpty()) references[Triple(e.trade,e.kind,e.amount)] = e
        if (local && e.posted && e.automatic) timeline.getOrPut(e.at) { ArrayList() }.add(e)
        if(local && e.active && e.automatic && e.orderKey.isNotEmpty())
            localOrders.getOrPut(e.orderKey) { ArrayList() }.add(e)
    }
    entries.forEach { index(it, true) }
    val conflicts = mutableListOf<Pair<Entry,Entry>>()
    var added = 0; var skipped = 0; var check = 0
    val redirect = HashMap<String,String>()
    for (row in incoming.entries.sortedBy { it.parent.isNotEmpty() }) {
        val previous = combined[row.id]
        if (previous != null) {
            if (previous == row || previous.copy(modified=row.modified)==row ||
                (previous.deleted>0 && row.deleted>0L)) skipped++
            else conflicts += previous to row
            continue
        }
        val same = events[row.event] ?: references[Triple(row.trade,row.kind,row.amount)]
        if (same != null) {
            redirect[row.id] = same.parent.ifEmpty { same.id }
            skipped++
            continue
        }
        var append = row
        if (row.parent.isNotEmpty()) {
            val targetId = redirect[row.parent] ?: row.parent
            val target = combined[targetId]
            // Evidence follows a deleted transaction into the trash. Never bring it back as new income.
            append = if(target!=null && !target.active && target.parent.isEmpty()) {
                row.copy(parent=targetId)
            } else if (target==null || target.parent.isNotEmpty() || !target.posted || target.amount != row.amount || target.kind != row.kind) {
                if (row.active) check++
                row.copy(parent="",review="原关联账目有改动，请核对")
            } else row.copy(parent=targetId)
        } else if (row.posted && row.automatic && !row.distinct) {
            // Compare with other devices only. Never collapse two rows in the same incoming ledger by amount.
            val near = timeline.subMap(row.at-120_000L,true,row.at+120_000L,true).values.any { group ->
                group.any { e ->
                    e.kind == row.kind && e.amount == row.amount &&
                        (row.isCounterpart(e) || (row.source==e.source && row.who==e.who && abs(row.at-e.at)<=30_000L))
                }
            }
            val sameOrder=localOrders[row.orderKey].orEmpty().any {
                it.kind==row.kind && abs(it.at-row.at)<=86_400_000L
            }
            if (near || sameOrder) {
                check++
                append = row.copy(review="与本机自动记录相近，请核对")
            }
        }
        combined[append.id] = append
        index(append,false)
        if (append.active && append.parent.isEmpty()) added++
    }
    val profile = if (entries.isEmpty() && profile == Profile()) incoming.profile else profile.copy(
        rules=incoming.profile.rules+profile.rules,
        budgets=incoming.profile.budgets+profile.budgets,
        customSpend=(profile.customSpend+incoming.profile.customSpend).distinct(),
        customIncome=(profile.customIncome+incoming.profile.customIncome).distinct(),
        opening=incoming.profile.opening+profile.opening
    )
    return MergePlan(Ledger(combined.values.sortedByDescending { it.at },profile).checkValid(),added,skipped,conflicts,check)
}
