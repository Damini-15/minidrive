package com.example.minidrive.repository;

import com.example.minidrive.entity.File;
import com.example.minidrive.entity.FileText;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface FileTextRepository extends JpaRepository<FileText, Long> {

    /**
     * Of the given files, those whose text contains q (ignoring case). Each row is
     * [fileId, short piece of text around the first hit]. Written in HQL rather than native SQL so
     * it runs unchanged on both MySQL and PostgreSQL.
     */
    @Query("""
            select t.fileId,
                   substring(cast(t.content as string), greatest(locate(lower(:q), lower(cast(t.content as string))) - 40, 1), 120)
            from FileText t
            where t.fileId in :ids and locate(lower(:q), lower(cast(t.content as string))) > 0
            """)
    List<Object[]> search(@Param("ids") Collection<Long> ids, @Param("q") String q);

    /** PDF and Word files that have not been read yet (uploaded before content search existed). */
    @Query("""
            select f from File f
            where f.isDeleted = false
              and (lower(f.fileName) like '%.pdf' or lower(f.fileName) like '%.docx')
              and not exists (select t.fileId from FileText t where t.fileId = f.id)
            """)
    List<File> findUnindexed();
}
