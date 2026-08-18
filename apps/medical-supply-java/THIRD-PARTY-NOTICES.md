# Third-party runtime dependencies

Medical Supply packages these dependencies for offline workstation use:

| Dependency | Version | License | SHA-256 |
|---|---:|---|---|
| Xerial SQLite JDBC | 3.53.1.0 | Apache-2.0 | `28aceecfcc9535645bd19fa988385703c7b89982c1506a6855f5942b4032eca6` |
| SLF4J API | 2.0.17 | MIT | `7b751d952061954d5abfed7181c1f645d336091b679891591d63329c622eb832` |
| SLF4J NOP provider | 2.0.17 | MIT | `3716f83649ec66161a2edefd4f49df34d1dd1c51cdcf941996c6987260f0a829` |

The SQLite database is stored under the signed-in Windows user's local Medical Supply application-data
folder, in an account-keyed subfolder. It is not stored beside the JAR and is never written to the shared
synchronized inventory folder.
