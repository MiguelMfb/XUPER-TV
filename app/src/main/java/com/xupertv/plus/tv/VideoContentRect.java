package com.xupertv.plus.tv;

/** Geometry only: letterbox margins must never receive the channel bug. */
final class VideoContentRect {
 static float[] fit(float viewportWidth,float viewportHeight,float width,float height,float pixels){
  if(viewportWidth<=0||viewportHeight<=0||width<=0||height<=0)return new float[]{0,0,0,0};
  float aspect=width*Math.max(.01f,pixels)/height;
  float w=Math.min(viewportWidth,viewportHeight*aspect),h=w/aspect;
  return new float[]{(viewportWidth-w)/2,(viewportHeight-h)/2,w,h};
 }
}
