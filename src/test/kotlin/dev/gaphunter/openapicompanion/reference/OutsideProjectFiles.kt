package dev.gaphunter.openapicompanion.reference

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess
import com.intellij.testFramework.VfsTestUtil
import com.intellij.testFramework.fixtures.CodeInsightTestFixture
import java.io.File
import java.io.IOException

/**
 * Files that exist but sit outside a light test project's content, so a test can show a ref doesn't reach them:
 * - [inMemory] puts one in the project's own in-memory file system, in a folder next to the source root, where `../`
 *   from the source root gets to it;
 * - [onDisk] writes a real file in a new temporary folder, reachable by an absolute path or a `file://` URI.
 *
 * Call [deleteAll] from the test's `tearDown`.
 */
class OutsideProjectFiles(private val fixture: CodeInsightTestFixture, private val disposable: Disposable) {
    private val folders = LinkedHashSet<VirtualFile>()
    private val realFolders = ArrayList<File>()

    /** The name of the project's source root, for a ref that climbs out of a folder and back into the project. */
    val sourceRootName: String get() = fixture.tempDirFixture.getFile("")!!.name

    fun inMemory(folder: String, relativePath: String, text: String): VirtualFile {
        val root = fixture.tempDirFixture.getFile("")!!.parent
        val file = WriteAction.computeAndWait<VirtualFile, IOException> { VfsTestUtil.createFile(root, "$folder/$relativePath", text) }
        folders += root.findChild(folder)!!
        return file
    }

    /** The file's path as the IDE writes it: `/tmp/.../name`, or `C:/.../name` on Windows. */
    fun onDisk(name: String, text: String): String {
        val folder = FileUtil.createTempDirectory("openapi-outside", null)
        realFolders += folder
        val file = File(folder, name).apply { writeText(text) }
        VfsRootAccess.allowRootAccess(disposable, folder.path)
        return LocalFileSystem.getInstance().refreshAndFindFileByIoFile(file)!!.path
    }

    fun deleteAll() {
        WriteAction.runAndWait<IOException> { folders.filter { it.isValid }.forEach { it.delete(this) } }
        folders.clear()
        realFolders.forEach { FileUtil.delete(it) }
        realFolders.clear()
    }

    companion object {
        fun fileUri(path: String) = "file://" + if (path.startsWith("/")) path else "/$path"

        /** [path] with its first character percent-encoded, so only a decoded check sees where it points. */
        fun encodeFirst(path: String) = "%" + "%02X".format(path[0].code) + path.substring(1)
    }
}
