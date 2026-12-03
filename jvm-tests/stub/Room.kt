package androidx.room
annotation class Entity(val tableName:String="", val indices:Array<Index> = [])
annotation class PrimaryKey(val autoGenerate:Boolean=false)
annotation class Index(vararg val value:String)
