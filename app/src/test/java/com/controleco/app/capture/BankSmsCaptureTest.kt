package com.controleco.app.capture

import android.os.Process
import android.provider.Telephony
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.controleco.app.AccBookApp
import com.controleco.app.data.db.AccountEntity
import com.controleco.app.data.db.CaptureChannel
import com.controleco.app.data.db.CapturedNotificationEntity
import com.controleco.app.data.db.DefaultData
import com.controleco.app.data.db.PendingStatus
import com.controleco.app.data.db.TxSource
import com.controleco.app.data.db.TxType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.shadows.ShadowTelephony.ShadowSms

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
        db.captureDao().clearAll()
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

    @Test
    @Suppress("DEPRECATION") // 旧构造器也可用于 Android 26–35 的通知样本。
    fun `a full bank notification can record a debit without SMS broadcast`() = runBlocking {
        val smsApp = "com.example.sms"
        ShadowSms.setDefaultSmsPackage(smsApp)
        val postedAt = System.currentTimeMillis()
        val notification = NotificationCompat.Builder(RuntimeEnvironment.getApplication(), "sms")
            .setWhen(postedAt)
            .setContentText("【招商银行】您账户4837于…")
            .setStyle(NotificationCompat.BigTextStyle().bigText(cmbCompletedDebitSms))
            .build()
        val controller = Robolectric.buildService(NotificationCaptureService::class.java).create()
        try {
            val service = controller.get()
            val posted = StatusBarNotification(
                smsApp, smsApp, 1, "sms", Process.myUid(), 0, 0,
                notification, Process.myUserHandle(), postedAt,
            )
            assertEquals(smsApp, Telephony.Sms.getDefaultSmsPackage(service))
            assertEquals(Process.myUserHandle(), posted.user)
            assertTrue(CaptureCenter.isSmsCaptureEnabled())
            assertTrue(CaptureCenter.isCaptureEnabled())
            assertNotNull(latestBankSmsNotification(notification, posted.postTime, System.currentTimeMillis()))
            service.onNotificationPosted(posted)
            val captures = withTimeout(5_000) {
                db.captureDao().observeRecentBySource(CaptureChannel.SMS, 10)
                    .first { entries -> entries.any { it.queued } }
            }
            val transaction = db.transactionDao().getAll().single()
            assertEquals(3023L, transaction.amountCents)
            assertEquals(postedAt, captures.single().postTime)
            assertEquals("短信通知", captures.single().title)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `the same SMS is paired once regardless of which delivery arrives first`() = runBlocking {
        CaptureCenter.onSmsReceived("95555", cmbCompletedDebitSms, receivedAt)
        repeat(2) {
            CaptureCenter.captureBankSms("", cmbCompletedDebitSms, receivedAt + 1_000, fromNotification = true)
        }
        assertEquals(1, db.transactionDao().getAll().size)

        // 两条正文相同但独立送达的短信仍要保留，各自只能配对一次。
        CaptureCenter.captureBankSms("", cmbCompletedDebitSms, receivedAt + 15_000, fromNotification = true)
        repeat(2) {
            CaptureCenter.onSmsReceived("95555", cmbCompletedDebitSms, receivedAt + 14_000)
        }
        assertEquals(2, db.transactionDao().getAll().size)
    }

    @Test
    fun `a notification update after the pairing window stays deduplicated`() = runBlocking {
        db.captureDao().insert(
            CapturedNotificationEntity(
                packageName = "SMS:招商银行",
                title = "短信通知",
                text = NotificationRules.normalize(cmbCompletedDebitSms),
                postTime = receivedAt,
                receivedAt = System.currentTimeMillis() - 75_000,
                source = CaptureChannel.SMS,
                matchedRule = "同一条银行短信已记录",
            ),
        )
        CaptureCenter.captureBankSms("", cmbCompletedDebitSms, receivedAt, fromNotification = true)
        assertEquals(0, db.transactionDao().getAll().size)
        assertEquals(1, db.captureDao().observeRecentBySource(CaptureChannel.SMS, 10).first().size)
    }

    @Test
    fun `private messages and preauthorization notifications stay out of the capture log`() = runBlocking {
        val unsigned = cmbCompletedDebitSms.removePrefix("【招商银行】")
        val freeze = "【招商银行】您账户4837于11月27日23:18在EXAMPLE预授权冻结JPY800.00（人民币33.40），请留意后续扣款通知。"
        for (body in listOf(unsigned, freeze)) {
            CaptureCenter.captureBankSms("", body, receivedAt, fromNotification = true)
        }
        assertEquals(0, db.transactionDao().getAll().size)
        assertEquals(0, db.captureDao().observeRecentBySource(CaptureChannel.SMS, 10).first().size)
    }

    @Test
    fun `a conversation update cannot replay an older bank message`() {
        val self = Person.Builder().setName("我").build()
        val sender = Person.Builder().setName("95555").build()
        val style = NotificationCompat.MessagingStyle(self)
            .addMessage(cmbCompletedDebitSms, receivedAt, sender)
            .addMessage("其他消息", receivedAt + 1_000, sender)
        val notification = NotificationCompat.Builder(RuntimeEnvironment.getApplication(), "sms")
            .setWhen(receivedAt + 1_000)
            .setStyle(style)
            .build()
        assertNull(latestBankSmsNotification(notification, receivedAt + 1_000, receivedAt + 1_000))

        val oldMessage = NotificationCompat.Builder(RuntimeEnvironment.getApplication(), "sms")
            .setWhen(receivedAt)
            .setContentText(cmbCompletedDebitSms)
            .build()
        assertNull(latestBankSmsNotification(oldMessage, receivedAt + 180_000, receivedAt + 180_000))
        assertNull(latestBankSmsNotification(oldMessage, receivedAt, receivedAt + 180_000))
    }
}
