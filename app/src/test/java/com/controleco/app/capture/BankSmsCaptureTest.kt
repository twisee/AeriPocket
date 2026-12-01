package com.controleco.app.capture

import com.controleco.app.AccBookApp
import com.controleco.app.data.db.AccountEntity
import com.controleco.app.data.db.DefaultData
import com.controleco.app.data.db.PendingStatus
import com.controleco.app.data.db.TxSource
import com.controleco.app.data.db.TxType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = AccBookApp::class)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class BankSmsCaptureTest {
    private val db get() = (RuntimeEnvironment.getApplication() as AccBookApp).db
    private val receivedAt = localMillis(2026, 11, 28, 19, 5)

    @Before
    fun enableAutoEntry() = runBlocking {
        DefaultData.seedIfNeeded(db)
        CaptureCenter.setSmsCaptureEnabled(true)
        CaptureCenter.setCaptureNotifyEnabled(false)
    }

    @After
    fun clearSmsEntries() = runBlocking {
        val source = "SMS:招商银行"
        db.pendingDao().getMergeable().filter { it.sourcePackage == source }
            .forEach { db.pendingDao().deleteById(it.id) }
        val ids = db.transactionDao().getAll().filter { it.externalId?.startsWith("NTF:$source|") == true }
            .map { it.id }
        db.transactionDao().deleteByIds(ids)
    }

    @Test
    fun `completed debit uses the card and completion time and a repeated delivery is ignored`() = runBlocking {
        db.accountDao().insert(AccountEntity(name = "招商银行(2532)"))
        val expectedAccountId = db.accountDao().insert(AccountEntity(name = "招商银行(4837)"))

        repeat(2) { CaptureCenter.onSmsReceived("95555", cmbCompletedDebitSms, receivedAt) }

        val transaction = db.transactionDao().getAll().single()
        assertEquals(TxType.EXPENSE, transaction.type)
        assertEquals(TxSource.BANK, transaction.source)
        assertEquals(3023L, transaction.amountCents)
        assertEquals(expectedAccountId, transaction.accountId)
        assertEquals(localMillis(2026, 11, 28, 18, 52), transaction.timestamp)
        assertEquals("EXAMPLE*EXAMPLE ONE\\CENTRAL TOWER SHOP", transaction.counterparty)
        val associated = db.pendingDao().findByDedupKey(transaction.externalId!!.removePrefix("NTF:"))!!
        assertEquals(PendingStatus.AUTO, associated.status)
        assertEquals("招商银行(4837)", associated.paymentInstrument)

        CaptureCenter.onSmsReceived("95555", cmbCompletedDebitSms, receivedAt + 1_000)
        assertEquals(2, db.transactionDao().getAll().size)
    }

    @Test
    fun `a debit already stored under the previous no-tail identity is not entered again`() = runBlocking {
        // 通用规则此前也识别金额，但生成的银行事件身份没有尾号。
        val oldStyle = cmbCompletedDebitSms.replace("完成扣款", "扣款")
        CaptureCenter.onSmsReceived("95555", oldStyle, receivedAt)
        val original = db.transactionDao().getAll().single()

        CaptureCenter.onSmsReceived("95555", cmbCompletedDebitSms, receivedAt)

        assertEquals(original.id, db.transactionDao().getAll().single().id)
    }
}
