import com.moneytracker.*
import java.time.LocalDate
fun ck(n:String, ok:Boolean){ println((if(ok)"PASS " else "FAIL ")+n); if(!ok) System.exit(1) }
fun tx(type:String, amt:Long, cur:String="CNY", rate:Double=0.0, ts:Long=0, cat:Long?=null, goal:Long?=null, acc:Long=1)=Tx(accountId=acc,amount=amt,currency=cur,exchangeRate=rate,transactionType=type,timestamp=ts,categoryId=cat,goalId=goal)
fun calcMain(){
  val l=listOf(tx("INCOME",100000),tx("EXPENSE",1850,cat=1),tx("REFUND",850,cat=1),tx("TRANSFER_OUT",5000),tx("TRANSFER_IN",3000),tx("TRANSFER_OUT",2000,goal=9))
  ck("balance", Calc.balance(1000,l)==1000+100000-1850+850-5000+3000-2000L)
  val s=Calc.summarize(l,2330.0,false)
  ck("transfer not income/expense", s.income==100000L && s.expense==1850L && s.refund==850L && s.netExpense==1000L && s.saved==2000L)
  ck("by category net", Calc.byCategory(l,2330.0,false)==listOf<Pair<Long?,Long>>(1L to 1000L))
  // historical rate must not change when latest changes
  val idrTx=tx("EXPENSE",2330000,"IDR",rate=2330.0)
  ck("hist rate", Calc.cny(idrTx,2500.0,false)==100000L && Calc.cny(idrTx,2500.0,true)==93200L)
  val cnyTx=tx("EXPENSE",1850,"CNY",rate=2330.0)
  ck("idr display", Calc.idr(cnyTx,2400.0,false)==43105L && Calc.idr(cnyTx,2400.0,true)==44400L)
  ck("original untouched", cnyTx.amount==1850L)
  ck("no rate -> 0 not crash", Calc.cny(tx("EXPENSE",1000,"IDR"),0.0,false)==0L)
  val a=Account(accountName="x",accountType="BANK",currency="IDR",initialBalance=0,currentBalance=2330000)
  ck("acct cny", Calc.accountCny(a,2330.0)==100000L)
  val b=Calc.buckets(Period.WEEK,l,LocalDate.of(2026,11,30),LocalDate.of(2026,12,7),2330.0,false)
  ck("buckets size", b.size==7)
}
