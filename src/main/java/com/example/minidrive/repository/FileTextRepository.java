package com.example.minidrive.repository;

import com.example.minidrive.entity.File;
import com.example.minidrive.entity.FileText;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface FileTextRepository extends JpaRepository<FileText, Long> {

    interface Match {
        Long getFileId();

        String getSnippet();
    }

    /** Of the given files, those whose text contains q, each with a short piece around the first hit. */
    @Query(value = """
            select file_id as fileId,
                   substring(content, greatest(locate(:q, content) - 40, 1), 120) as snippet
            from file_texts
            where file_id in (:ids) and locate(:q, content) > 0
            """, nativeQuery = true)
    List<Match> search(@Param("ids") Collection<Long> ids, @Param("q") String q);

    /** PDF and Word files that have not been read yet (uploaded before content search existed). */
    @Query("""
            select f from File f
            where f.isDeleted = false
              and (lower(f.fileName) like '%.pdf' or lower(f.fileName) like '%.docx')
              and not exists (select t.fileId from FileText t where t.fileId = f.id)
            """)
    List<File> findUnindexed();
}
