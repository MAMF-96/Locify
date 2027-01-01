package com.geosleuth

import android.app.Application
import com.geosleuth.data.CaseStore
import com.geosleuth.data.Settings
import com.geosleuth.engine.PythonHost
import com.geosleuth.engine.SkillHost
import java.io.File

class App : Application() {
  val settings by lazy { Settings(this) }
  val cases by lazy { CaseStore(File(noBackupFilesDir, "cases")) }
  val host: SkillHost by lazy { PythonHost(this) }
}
