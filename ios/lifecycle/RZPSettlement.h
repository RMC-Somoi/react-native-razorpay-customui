#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface RZPNativeError : NSObject

@property (nonatomic, copy, readonly) NSString *code;
@property (nonatomic, copy, readonly) NSString *message;
@property (nonatomic, copy, readonly, nullable) NSDictionary<NSString *, id> *details;

+ (instancetype)errorWithCode:(NSString *)code message:(NSString *)message;
+ (instancetype)errorWithCode:(NSString *)code
                       message:(NSString *)message
                       details:(nullable NSDictionary<NSString *, id> *)details;

@end

@protocol RZPSettlementTarget <NSObject>

- (void)resolve:(NSString *)value;
- (void)reject:(RZPNativeError *)error;

@end

@interface RZPSettlement : NSObject

+ (instancetype)onceWithTarget:(id<RZPSettlementTarget>)target;

- (BOOL)registerOnSettled:(dispatch_block_t)onSettled;

- (void)resolve:(NSString *)value;
- (void)reject:(RZPNativeError *)error;

@end

NS_ASSUME_NONNULL_END
