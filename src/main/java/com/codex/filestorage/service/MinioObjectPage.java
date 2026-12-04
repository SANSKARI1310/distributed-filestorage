package com.codex.filestorage.service;

import java.util.List;
public record MinioObjectPage 
(
    List<MinioObjectInfo> objects,
    String nextStartAfter
){

}
