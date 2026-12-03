import com.moneytracker.*
import java.time.LocalDate
import java.time.ZoneId
fun check1(n:String, ok:Boolean){ println((if(ok)"PASS " else "FAIL ")+n); if(!ok) System.exit(1) }
fun logicMain(){
  check1("fmt cny", Fmt.cny(-1850)=="-¥18.50" && Fmt.cny(141687)=="¥1,416.87")
  check1("fmt idr", Fmt.idr(3304000)=="Rp3.304.000" && Fmt.idr(-43105)=="-Rp43.105")
  check1("fen->idr", fenToIdr(1850,2330.0)==43105L)
  check1("idr->fen", idrToFen(43105,2330.0)==1850L)
  check1("parse cny", parseMinor("18.50","CNY")==1850L && parseMinor("1,000","CNY")==100000L && parseMinor("0","CNY")==null && parseMinor("abc","CNY")==null && parseMinor("-5","CNY")==null)
  check1("parse idr", parseMinor("43.105","IDR")==43105L && parseMinor("43105","IDR")==43105L)
  val a=Parser.parse("支付宝 付款成功 ¥18.50 向 瑞幸咖啡 付款")
  check1("alipay expense", a.type=="EXPENSE" && a.amountFen==1850L && a.merchant=="瑞幸咖啡")
  val b=Parser.parse("你已支付¥1,234.50 商户：美团外卖")
  check1("wechat expense", b.type=="EXPENSE" && b.amountFen==123450L && b.merchant=="美团外卖")
  check1("income", Parser.parse("收款到账 ¥200.00").type=="INCOME")
  check1("refund", Parser.parse("退款成功 ¥18.50 已退回").let{it.type=="REFUND"&&it.amountFen==1850L})
  check1("cancel", Parser.parse("支付失败 订单已取消 ¥18.50").type=="CANCELLED")
  check1("chat ignored", !Parser.parse("张三: 晚上吃饭吗").isPayment)
  check1("no amount", Parser.parse("付款成功").let{it.isPayment&&it.amountFen==null})
  check1("yuan suffix", Parser.parse("已支付 18.5元").amountFen==1850L)
  val now=LocalDate.of(2026,12,2).atTime(12,0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
  val m=Rng.dates(Period.MONTH,now,0,1); check1("month", m.first==LocalDate.of(2026,12,1)&&m.second==LocalDate.of(2027,1,1))
  val m2=Rng.dates(Period.MONTH,now,0,25); check1("month start25", m2.first==LocalDate.of(2026,11,25)&&m2.second==LocalDate.of(2026,12,25))
  val m3=Rng.dates(Period.MONTH,now,-1,1); check1("prev month", m3.first==LocalDate.of(2026,11,1))
  val w=Rng.dates(Period.WEEK,now,0,1); check1("week", w.first==LocalDate.of(2026,11,30))
  val y=Rng.dates(Period.YEAR,now,0,1); check1("year", y.first==LocalDate.of(2026,1,1))
}
