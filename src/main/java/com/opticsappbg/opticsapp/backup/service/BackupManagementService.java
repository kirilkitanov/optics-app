package com.opticsappbg.opticsapp.backup.service;

import org.springframework.stereotype.Service;
import com.opticsappbg.opticsapp.web.dto.BackupInfo;

import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.ZoneId;

import java.nio.file.Path;
import java.util.List;

@Service
public class BackupManagementService {

    private final BackupService backupService;

    public BackupManagementService(BackupService backupService) {
        this.backupService = backupService;
    }

    public void restoreBackup(String fileName) throws Exception {
        backupService.restoreBackup(fileName);
    }

    public void createBackup() throws Exception {
        backupService.createBackup();
    }

    public List<Path> getBackups() throws Exception {
        return backupService.getBackups();
    }

    public List<BackupInfo> getBackupInfos() throws Exception {
        return backupService.getBackups().stream()
                .map(path -> {
                    try {
                        String fileName = path.getFileName().toString();
                        LocalDateTime date = LocalDateTime.ofInstant(
                                Files.getLastModifiedTime(path).toInstant(),
                                ZoneId.systemDefault()
                        );
                        long sizeInBytes = Files.size(path);
                        String size = String.format(
                                "%.2f MB",
                                sizeInBytes / (1024.0 * 1024.0)
                        );
                        return new BackupInfo(fileName, date, size);
                    } catch (Exception exception) {
                        throw new RuntimeException(
                                "Не може да се прочете информацията за архив: "
                                        + path.getFileName(),
                                exception
                        );
                    }
                })
                .toList();
    }

    public void deleteBackup(String fileName) throws Exception {
        backupService.deleteBackup(fileName);
    }

    public boolean isValidBackup(String fileName) throws Exception {
        return backupService.isValidBackup(fileName);
    }

    public void setBackupDirectory(String directory) throws Exception {
        backupService.setBackupDirectory(directory);
    }

    public String getBackupDirectory() {
        return backupService.getBackupDirectory();
    }
}
